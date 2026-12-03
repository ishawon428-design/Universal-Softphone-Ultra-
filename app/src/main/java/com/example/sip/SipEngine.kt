package com.example.sip

import com.example.data.local.SipAccountEntity
import com.example.data.local.SoftphoneRepository
import com.example.domain.model.CallState
import com.example.domain.model.SipRegistrationState
import com.example.domain.model.SipRuntimeStatus
import com.example.domain.model.SipTransport
import com.example.security.RedactingLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLSocketFactory

sealed class SipCallEvent {
    data class OutgoingProgress(
        val callId: String,
        val state: CallState,
        val codec: String = "G.711 PCMU",
        val srtpActive: Boolean = false,
        val rttMs: Int = 0,
        val reason: String? = null
    ) : SipCallEvent()

    data class IncomingCall(
        val callId: String,
        val accountId: Long,
        val accountLabel: String,
        val callerUri: String,
        val callerNumber: String,
        val sdpOffer: ParsedSdp?
    ) : SipCallEvent()

    data class RemoteTerminated(val callId: String, val reason: String) : SipCallEvent()
}

private data class SipTransportSession(
    val accountId: Long,
    val transport: SipTransport,
    val host: String,
    val port: Int,
    val localIp: String,
    val localPort: Int,
    val udpSocket: DatagramSocket? = null,
    val tcpSocket: Socket? = null,
    var listenerJob: Job? = null,
    var keepAliveJob: Job? = null
)

private data class SipDialogState(
    val callId: String,
    val accountId: Long,
    val targetUri: String,
    val fromHeader: String,
    var toHeader: String,
    var cseq: Int,
    var lastInviteRequest: SipMessage? = null,
    var remoteSdp: ParsedSdp? = null,
    var isIncoming: Boolean = false
)

/**
 * Pure-Kotlin RFC 3261 SIP User Agent Engine supporting UDP/TCP/TLS sockets,
 * Digest challenge auth, OPTIONS keepalive, STUN NAT discovery, INVITE/ACK/BYE/CANCEL/REFER,
 * and RTP/G.711 audio sessions.
 */
class SipEngine(
    private val repository: SoftphoneRepository,
    private val stunClient: StunClient,
    val rtpEngine: RtpAudioEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _accountStatuses = MutableStateFlow<Map<Long, SipRuntimeStatus>>(emptyMap())
    val accountStatuses: StateFlow<Map<Long, SipRuntimeStatus>> = _accountStatuses.asStateFlow()

    private val _callEvents = MutableSharedFlow<SipCallEvent>(extraBufferCapacity = 32)
    val callEvents: SharedFlow<SipCallEvent> = _callEvents.asSharedFlow()

    private val sessions = ConcurrentHashMap<Long, SipTransportSession>()
    private val dialogs = ConcurrentHashMap<String, SipDialogState>()
    private val pendingRegisterTiming = ConcurrentHashMap<String, Long>()
    private val pendingOptionsTiming = ConcurrentHashMap<String, Long>()

    fun registerAccount(account: SipAccountEntity) {
        scope.launch {
            if (!account.isEnabled) {
                unregisterAccount(account.id)
                return@launch
            }
            val password = repository.decryptSipPassword(account)
            updateStatus(account.id, SipRegistrationState.REGISTERING, "Connecting via ${account.transport}...")
            repository.updateSipRegistrationStatus(account.id, SipRegistrationState.REGISTERING.name, "Registering...")

            val targetHost = account.outboundProxy.ifBlank {
                account.registrar.ifBlank { account.domain }
            }
            val transport = runCatching { SipTransport.valueOf(account.transport) }
                .getOrDefault(SipTransport.UDP)

            // STUN discovery if ICE/STUN configured
            val stunResult = if (account.iceEnabled && account.stunServer.isNotBlank()) {
                stunClient.discoverMappedAddress(account.stunServer)
            } else null

            val localIp = stunResult?.mappedIp ?: discoverLocalIpv4Address()

            closeTransportSession(account.id)
            val created = openTransport(account.id, transport, targetHost, account.port, localIp)
            if (created == null) {
                val msg = "Unable to connect ${transport.name} socket to $targetHost:${account.port}"
                updateStatus(account.id, SipRegistrationState.ERROR, msg, stunResult?.rttMs, stunResult?.mappedIp)
                repository.updateSipRegistrationStatus(account.id, SipRegistrationState.ERROR.name, msg)
                repository.logSipEvent(account.id, account.label, "REGISTRATION_FAILED", msg)
                return@launch
            }

            sessions[account.id] = created
            startIncomingReader(created, account, password)
            sendRegisterPacket(created, account, password, expiresSec = 300)

            // Schedule periodic OPTIONS keepalive
            created.keepAliveJob = scope.launch {
                val intervalMs = account.keepAliveSeconds.coerceIn(15, 300) * 1000L
                while (isActive) {
                    delay(intervalMs)
                    val cid = SipProtocol.generateCallId(created.localIp)
                    pendingOptionsTiming[cid] = System.currentTimeMillis()
                    val optionsMsg = SipProtocol.buildOptions(
                        username = account.username,
                        domain = account.domain,
                        targetHost = targetHost,
                        port = account.port,
                        localIp = created.localIp,
                        localPort = created.localPort,
                        transport = transport.name,
                        callId = cid,
                        cseq = 1
                    )
                    sendRaw(created, optionsMsg)
                }
            }
        }
    }

    fun unregisterAccount(accountId: Long) {
        scope.launch {
            val session = sessions[accountId]
            val account = repository.getSipAccountById(accountId)
            if (session != null && account != null) {
                val password = repository.decryptSipPassword(account)
                sendRegisterPacket(session, account, password, expiresSec = 0)
            }
            closeTransportSession(accountId)
            updateStatus(accountId, SipRegistrationState.UNREGISTERED, "Unregistered")
            repository.updateSipRegistrationStatus(accountId, SipRegistrationState.UNREGISTERED.name, "Unregistered")
        }
    }

    fun reRegisterAllEnabled() {
        scope.launch {
            val accounts = repository.getAllSipAccountsOnce().filter { it.isEnabled }
            accounts.forEach { acc ->
                updateStatus(acc.id, SipRegistrationState.RECONNECTING, "Reconnecting on network change...")
                registerAccount(acc)
            }
        }
    }

    suspend fun startOutgoingCall(
        account: SipAccountEntity,
        targetNumber: String,
        enableAec: Boolean,
        enableNs: Boolean,
        enableAgc: Boolean,
        adaptiveJitter: Boolean
    ): String {
        val session = sessions[account.id]
        val localIp = session?.localIp ?: discoverLocalIpv4Address()
        val callId = SipProtocol.generateCallId(localIp)

        if (session == null) {
            registerAccount(account)
            delay(350)
        }
        val activeSession = sessions[account.id]
        if (activeSession == null) {
            _callEvents.emit(
                SipCallEvent.OutgoingProgress(
                    callId = callId,
                    state = CallState.FAILED,
                    reason = "SIP account '${account.label}' is not connected. Verify server/domain and network."
                )
            )
            return callId
        }

        val rtpPort = rtpEngine.openLocalPort()
        val codecs = account.codecPriority.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val sdpOffer = SipProtocol.buildSdpOffer(
            localIp = activeSession.localIp,
            rtpPort = rtpPort,
            codecs = codecs,
            srtpEnabled = account.srtpEnabled
        )
        val fromTag = SipProtocol.generateTag()
        val branch = SipProtocol.generateBranch()
        val targetUri = if (targetNumber.contains("@")) "sip:$targetNumber" else "sip:$targetNumber@${account.domain}"
        val fromHeader = "\"${account.username}\" <sip:${account.username}@${account.domain}>;tag=$fromTag"
        val toHeader = "<$targetUri>"

        dialogs[callId] = SipDialogState(
            callId = callId,
            accountId = account.id,
            targetUri = targetUri,
            fromHeader = fromHeader,
            toHeader = toHeader,
            cseq = 1
        )

        val invite = SipProtocol.buildInvite(
            username = account.username,
            domain = account.domain,
            targetNumberOrUri = targetNumber,
            port = account.port,
            localIp = activeSession.localIp,
            localPort = activeSession.localPort,
            transport = activeSession.transport.name,
            callId = callId,
            cseq = 1,
            fromTag = fromTag,
            branch = branch,
            sdpBody = sdpOffer
        )
        val sent = sendRaw(activeSession, invite)
        if (!sent) {
            _callEvents.emit(
                SipCallEvent.OutgoingProgress(
                    callId = callId,
                    state = CallState.FAILED,
                    reason = "Failed to transmit SIP INVITE to ${activeSession.host}:${activeSession.port}"
                )
            )
        } else {
            _callEvents.emit(
                SipCallEvent.OutgoingProgress(
                    callId = callId,
                    state = CallState.DIALING,
                    codec = codecs.firstOrNull() ?: "PCMU",
                    srtpActive = account.srtpEnabled
                )
            )
            // Keep audio parameters ready when 200 OK arrives
            pendingAudioPrefs[callId] = AudioSessionPrefs(enableAec, enableNs, enableAgc, adaptiveJitter)
        }
        return callId
    }

    fun answerIncomingCall(
        callId: String,
        enableAec: Boolean,
        enableNs: Boolean,
        enableAgc: Boolean,
        adaptiveJitter: Boolean
    ) {
        scope.launch {
            val dialog = dialogs[callId] ?: return@launch
            val session = sessions[dialog.accountId] ?: return@launch
            val account = repository.getSipAccountById(dialog.accountId) ?: return@launch
            val req = dialog.lastInviteRequest ?: return@launch

            val rtpPort = rtpEngine.openLocalPort()
            val codecs = account.codecPriority.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val sdpAnswer = SipProtocol.buildSdpOffer(
                localIp = session.localIp,
                rtpPort = rtpPort,
                codecs = codecs,
                srtpEnabled = account.srtpEnabled
            )
            val toTag = dialog.toHeader.substringAfter("tag=", "").ifBlank { SipProtocol.generateTag() }
            val response = SipProtocol.buildResponse(
                request = req,
                statusCode = 200,
                reasonPhrase = "OK",
                toTag = toTag,
                contactUri = "sip:${account.username}@${session.localIp}:${session.localPort};transport=${session.transport.name.lowercase()}",
                contentType = "application/sdp",
                body = sdpAnswer
            )
            sendRaw(session, response)
            dialog.remoteSdp?.let { remote ->
                rtpEngine.startSession(
                    remoteIp = remote.remoteIp,
                    remoteRtpPort = remote.remoteAudioPort,
                    codec = remote.codecs.firstOrNull() ?: "PCMU",
                    enableAec = enableAec,
                    enableNs = enableNs,
                    enableAgc = enableAgc,
                    adaptiveJitter = adaptiveJitter
                )
            }
        }
    }

    fun rejectIncomingCall(callId: String) {
        scope.launch {
            val dialog = dialogs.remove(callId) ?: return@launch
            val session = sessions[dialog.accountId] ?: return@launch
            val req = dialog.lastInviteRequest ?: return@launch
            val resp = SipProtocol.buildResponse(req, 486, "Busy Here", SipProtocol.generateTag())
            sendRaw(session, resp)
            rtpEngine.stopSession()
        }
    }

    fun setHold(callId: String, hold: Boolean) {
        rtpEngine.setHold(hold)
        scope.launch {
            val dialog = dialogs[callId] ?: return@launch
            val session = sessions[dialog.accountId] ?: return@launch
            val account = repository.getSipAccountById(dialog.accountId) ?: return@launch
            val rtpPort = rtpEngine.openLocalPort()
            val sdp = SipProtocol.buildSdpOffer(
                localIp = session.localIp,
                rtpPort = rtpPort,
                srtpEnabled = account.srtpEnabled,
                direction = if (hold) "sendonly" else "sendrecv"
            )
            dialog.cseq += 1
            val reinvite = SipProtocol.buildSimpleInDialogRequest(
                method = "INVITE",
                requestUri = dialog.targetUri,
                fromHeader = dialog.fromHeader,
                toHeader = dialog.toHeader,
                localIp = session.localIp,
                localPort = session.localPort,
                transport = session.transport.name,
                callId = callId,
                cseqNum = dialog.cseq,
                contentType = "application/sdp",
                body = sdp
            )
            sendRaw(session, reinvite)
        }
    }

    fun transferCall(callId: String, transferTarget: String) {
        scope.launch {
            val dialog = dialogs[callId] ?: return@launch
            val session = sessions[dialog.accountId] ?: return@launch
            val account = repository.getSipAccountById(dialog.accountId) ?: return@launch
            val referTo = if (transferTarget.contains("@")) "<sip:$transferTarget>" else "<sip:$transferTarget@${account.domain}>"
            dialog.cseq += 1
            val refer = SipProtocol.buildSimpleInDialogRequest(
                method = "REFER",
                requestUri = dialog.targetUri,
                fromHeader = dialog.fromHeader,
                toHeader = dialog.toHeader,
                localIp = session.localIp,
                localPort = session.localPort,
                transport = session.transport.name,
                callId = callId,
                cseqNum = dialog.cseq,
                extraHeaders = mapOf(
                    "Refer-To" to referTo,
                    "Referred-By" to dialog.fromHeader
                )
            )
            sendRaw(session, refer)
            repository.logSipEvent(account.id, account.label, "SIP_REFER", "Sent call transfer REFER")
        }
    }

    fun sendDtmf(callId: String, digit: Char) {
        rtpEngine.sendDtmfDigit(digit)
        scope.launch {
            val dialog = dialogs[callId] ?: return@launch
            val session = sessions[dialog.accountId] ?: return@launch
            dialog.cseq += 1
            val infoBody = "Signal=$digit\r\nDuration=160\r\n"
            val info = SipProtocol.buildSimpleInDialogRequest(
                method = "INFO",
                requestUri = dialog.targetUri,
                fromHeader = dialog.fromHeader,
                toHeader = dialog.toHeader,
                localIp = session.localIp,
                localPort = session.localPort,
                transport = session.transport.name,
                callId = callId,
                cseqNum = dialog.cseq,
                contentType = "application/dtmf-relay",
                body = infoBody
            )
            sendRaw(session, info)
        }
    }

    fun endCall(callId: String, wasConnected: Boolean) {
        scope.launch {
            val dialog = dialogs.remove(callId)
            rtpEngine.stopSession()
            if (dialog != null) {
                val session = sessions[dialog.accountId]
                if (session != null) {
                    dialog.cseq += 1
                    val method = if (wasConnected) "BYE" else "CANCEL"
                    val msg = SipProtocol.buildSimpleInDialogRequest(
                        method = method,
                        requestUri = dialog.targetUri,
                        fromHeader = dialog.fromHeader,
                        toHeader = dialog.toHeader,
                        localIp = session.localIp,
                        localPort = session.localPort,
                        transport = session.transport.name,
                        callId = callId,
                        cseqNum = dialog.cseq
                    )
                    sendRaw(session, msg)
                }
            }
        }
    }

    private data class AudioSessionPrefs(
        val aec: Boolean,
        val ns: Boolean,
        val agc: Boolean,
        val adaptiveJitter: Boolean
    )

    private val pendingAudioPrefs = ConcurrentHashMap<String, AudioSessionPrefs>()

    private suspend fun sendRegisterPacket(
        session: SipTransportSession,
        account: SipAccountEntity,
        password: String,
        expiresSec: Int,
        challenge: DigestChallenge? = null,
        cseq: Int = 1
    ) {
        val callId = "reg-${account.id}@${session.localIp}"
        val fromTag = SipProtocol.generateTag()
        val branch = SipProtocol.generateBranch()
        val targetHost = account.registrar.ifBlank { account.domain }
        val requestUri = "sip:$targetHost:${account.port};transport=${session.transport.name.lowercase()}"
        val authHeaderName = if (challenge?.isProxy == true) "Proxy-Authorization" else "Authorization"
        val authValue = challenge?.let {
            SipProtocol.buildDigestAuthHeader(
                challenge = it,
                username = account.authId.ifBlank { account.username },
                password = password,
                method = "REGISTER",
                uri = requestUri
            )
        }
        val packet = SipProtocol.buildRegister(
            username = account.username,
            domain = account.domain,
            registrarHost = targetHost,
            port = account.port,
            localIp = session.localIp,
            localPort = session.localPort,
            transport = session.transport.name,
            callId = callId,
            cseq = cseq,
            fromTag = fromTag,
            branch = branch,
            expiresSec = expiresSec,
            authHeaderName = if (authValue != null) authHeaderName else null,
            authHeaderValue = authValue
        )
        pendingRegisterTiming[callId] = System.currentTimeMillis()
        sendRaw(session, packet)
    }

    private fun startIncomingReader(
        session: SipTransportSession,
        account: SipAccountEntity,
        password: String
    ) {
        session.listenerJob = scope.launch {
            var registerAuthAttempted = false
            val buffer = ByteArray(8192)
            while (isActive) {
                val raw = receiveRaw(session, buffer) ?: continue
                val msg = SipProtocol.parseMessage(raw) ?: continue
                handleIncomingMessage(session, account, password, msg, registerAuthAttempted) {
                    registerAuthAttempted = true
                }
            }
        }
    }

    private suspend fun handleIncomingMessage(
        session: SipTransportSession,
        account: SipAccountEntity,
        password: String,
        msg: SipMessage,
        registerAuthAttempted: Boolean,
        markRegisterAuthAttempted: () -> Unit
    ) {
        val callId = msg.callId()
        if (!msg.isRequest) {
            val cseqMethod = msg.cseq().substringAfter(" ", "").uppercase()
            when (cseqMethod) {
                "REGISTER" -> {
                    val rtt = pendingRegisterTiming.remove(callId)?.let {
                        (System.currentTimeMillis() - it).toInt().coerceAtLeast(1)
                    }
                    when (msg.statusCode) {
                        in 100..199 -> Unit
                        200 -> {
                            val detail = "Registered (${session.transport.name} • ${rtt ?: 0}ms RTT)"
                            updateStatus(account.id, SipRegistrationState.REGISTERED, detail, rtt, session.localIp)
                            repository.updateSipRegistrationStatus(account.id, SipRegistrationState.REGISTERED.name, detail)
                            repository.logSipEvent(account.id, account.label, "REGISTERED", detail, rtt)
                        }
                        401, 407 -> {
                            val challenge = SipProtocol.parseDigestChallenge(msg)
                            if (challenge != null && !registerAuthAttempted && password.isNotEmpty()) {
                                markRegisterAuthAttempted()
                                sendRegisterPacket(session, account, password, 300, challenge, cseq = 2)
                            } else {
                                val err = "Auth failed (${msg.statusCode} ${msg.reasonPhrase})"
                                updateStatus(account.id, SipRegistrationState.ERROR, err, rtt)
                                repository.updateSipRegistrationStatus(account.id, SipRegistrationState.ERROR.name, err)
                                repository.logSipEvent(account.id, account.label, "REGISTRATION_FAILED", err, rtt)
                            }
                        }
                        else -> {
                            val err = "SIP ${msg.statusCode} ${msg.reasonPhrase}"
                            updateStatus(account.id, SipRegistrationState.ERROR, err, rtt)
                            repository.updateSipRegistrationStatus(account.id, SipRegistrationState.ERROR.name, err)
                            repository.logSipEvent(account.id, account.label, "REGISTRATION_FAILED", err, rtt)
                        }
                    }
                }
                "OPTIONS" -> {
                    val rtt = pendingOptionsTiming.remove(callId)?.let {
                        (System.currentTimeMillis() - it).toInt().coerceAtLeast(1)
                    }
                    if (rtt != null && msg.statusCode in 200..499) {
                        val current = _accountStatuses.value[account.id]
                        if (current != null) {
                            updateStatus(account.id, current.state, current.statusDetail, rtt, session.localIp)
                        }
                    }
                }
                "INVITE" -> {
                    val dialog = dialogs[callId] ?: return
                    when (msg.statusCode) {
                        100 -> Unit
                        180, 183 -> {
                            _callEvents.emit(SipCallEvent.OutgoingProgress(callId, CallState.RINGING))
                        }
                        200 -> {
                            val toHdr = msg.header("To") ?: dialog.toHeader
                            dialog.toHeader = toHdr
                            val ack = SipProtocol.buildAck(
                                requestUri = dialog.targetUri,
                                fromHeader = dialog.fromHeader,
                                toHeader = toHdr,
                                localIp = session.localIp,
                                localPort = session.localPort,
                                transport = session.transport.name,
                                callId = callId,
                                cseqNum = dialog.cseq
                            )
                            sendRaw(session, ack)
                            val parsedSdp = SipProtocol.parseSdp(msg.body)
                            dialog.remoteSdp = parsedSdp
                            val prefs = pendingAudioPrefs.remove(callId)
                                ?: AudioSessionPrefs(true, true, true, true)
                            if (parsedSdp != null) {
                                rtpEngine.startSession(
                                    remoteIp = parsedSdp.remoteIp,
                                    remoteRtpPort = parsedSdp.remoteAudioPort,
                                    codec = parsedSdp.codecs.firstOrNull() ?: "PCMU",
                                    enableAec = prefs.aec,
                                    enableNs = prefs.ns,
                                    enableAgc = prefs.agc,
                                    adaptiveJitter = prefs.adaptiveJitter
                                )
                            }
                            _callEvents.emit(
                                SipCallEvent.OutgoingProgress(
                                    callId = callId,
                                    state = CallState.ACTIVE,
                                    codec = parsedSdp?.codecs?.firstOrNull() ?: "PCMU",
                                    srtpActive = parsedSdp?.srtpCryptoLine != null || account.srtpEnabled
                                )
                            )
                        }
                        401, 407 -> {
                            val challenge = SipProtocol.parseDigestChallenge(msg)
                            if (challenge != null && password.isNotEmpty() && dialog.cseq == 1) {
                                val ack = SipProtocol.buildAck(
                                    requestUri = dialog.targetUri,
                                    fromHeader = dialog.fromHeader,
                                    toHeader = msg.header("To") ?: dialog.toHeader,
                                    localIp = session.localIp,
                                    localPort = session.localPort,
                                    transport = session.transport.name,
                                    callId = callId,
                                    cseqNum = dialog.cseq
                                )
                                sendRaw(session, ack)
                                dialog.cseq += 1
                                val authHeaderName = if (challenge.isProxy) "Proxy-Authorization" else "Authorization"
                                val authVal = SipProtocol.buildDigestAuthHeader(
                                    challenge = challenge,
                                    username = account.authId.ifBlank { account.username },
                                    password = password,
                                    method = "INVITE",
                                    uri = dialog.targetUri
                                )
                                val rtpPort = rtpEngine.openLocalPort()
                                val sdpOffer = SipProtocol.buildSdpOffer(
                                    localIp = session.localIp,
                                    rtpPort = rtpPort,
                                    srtpEnabled = account.srtpEnabled
                                )
                                val retryInvite = SipProtocol.buildInvite(
                                    username = account.username,
                                    domain = account.domain,
                                    targetNumberOrUri = dialog.targetUri,
                                    port = account.port,
                                    localIp = session.localIp,
                                    localPort = session.localPort,
                                    transport = session.transport.name,
                                    callId = callId,
                                    cseq = dialog.cseq,
                                    fromTag = msg.fromTag().ifBlank { SipProtocol.generateTag() },
                                    branch = SipProtocol.generateBranch(),
                                    sdpBody = sdpOffer,
                                    authHeaderName = authHeaderName,
                                    authHeaderValue = authVal
                                )
                                sendRaw(session, retryInvite)
                            } else {
                                _callEvents.emit(
                                    SipCallEvent.OutgoingProgress(
                                        callId = callId,
                                        state = CallState.FAILED,
                                        reason = "SIP Auth Failed (${msg.statusCode})"
                                    )
                                )
                            }
                        }
                        in 400..699 -> {
                            dialogs.remove(callId)
                            rtpEngine.stopSession()
                            _callEvents.emit(
                                SipCallEvent.OutgoingProgress(
                                    callId = callId,
                                    state = CallState.FAILED,
                                    reason = "SIP ${msg.statusCode} ${msg.reasonPhrase}"
                                )
                            )
                        }
                    }
                }
            }
        } else {
            when (msg.method) {
                "OPTIONS" -> {
                    val ok = SipProtocol.buildResponse(msg, 200, "OK", SipProtocol.generateTag())
                    sendRaw(session, ok)
                }
                "INVITE" -> {
                    val toTag = SipProtocol.generateTag()
                    val ringing = SipProtocol.buildResponse(
                        request = msg,
                        statusCode = 180,
                        reasonPhrase = "Ringing",
                        toTag = toTag,
                        contactUri = "sip:${account.username}@${session.localIp}:${session.localPort}"
                    )
                    sendRaw(session, ringing)

                    val fromHdr = msg.header("From").orEmpty()
                    val callerUri = Regex("<([^>]+)>").find(fromHdr)?.groupValues?.getOrNull(1) ?: fromHdr
                    val callerNumber = callerUri.substringAfter("sip:").substringBefore("@")
                    val parsedOffer = SipProtocol.parseSdp(msg.body)
                    dialogs[callId] = SipDialogState(
                        callId = callId,
                        accountId = account.id,
                        targetUri = callerUri,
                        fromHeader = msg.header("To").orEmpty() + ";tag=$toTag",
                        toHeader = fromHdr,
                        cseq = 1,
                        lastInviteRequest = msg,
                        remoteSdp = parsedOffer,
                        isIncoming = true
                    )
                    _callEvents.emit(
                        SipCallEvent.IncomingCall(
                            callId = callId,
                            accountId = account.id,
                            accountLabel = account.label,
                            callerUri = callerUri,
                            callerNumber = callerNumber,
                            sdpOffer = parsedOffer
                        )
                    )
                }
                "BYE", "CANCEL" -> {
                    val ok = SipProtocol.buildResponse(msg, 200, "OK", SipProtocol.generateTag())
                    sendRaw(session, ok)
                    dialogs.remove(callId)
                    rtpEngine.stopSession()
                    _callEvents.emit(SipCallEvent.RemoteTerminated(callId, "Remote party ended call"))
                }
            }
        }
    }

    private suspend fun openTransport(
        accountId: Long,
        transport: SipTransport,
        host: String,
        port: Int,
        localIp: String
    ): SipTransportSession? = withContext(Dispatchers.IO) {
        runCatching {
            when (transport) {
                SipTransport.UDP -> {
                    val udp = DatagramSocket().apply { soTimeout = 1200 }
                    SipTransportSession(
                        accountId = accountId,
                        transport = transport,
                        host = host,
                        port = port,
                        localIp = localIp,
                        localPort = udp.localPort,
                        udpSocket = udp
                    )
                }
                SipTransport.TCP -> {
                    val tcp = Socket().apply {
                        connect(InetSocketAddress(host, port), 4000)
                        soTimeout = 1200
                    }
                    SipTransportSession(
                        accountId = accountId,
                        transport = transport,
                        host = host,
                        port = port,
                        localIp = localIp,
                        localPort = tcp.localPort,
                        tcpSocket = tcp
                    )
                }
                SipTransport.TLS -> {
                    val tls = SSLSocketFactory.getDefault().createSocket().apply {
                        connect(InetSocketAddress(host, port), 5000)
                        soTimeout = 1200
                    }
                    SipTransportSession(
                        accountId = accountId,
                        transport = transport,
                        host = host,
                        port = port,
                        localIp = localIp,
                        localPort = tls.localPort,
                        tcpSocket = tls
                    )
                }
            }
        }.onFailure {
            RedactingLogger.w("SipEngine", "Transport open failed: ${it.message}")
        }.getOrNull()
    }

    private suspend fun sendRaw(session: SipTransportSession, message: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = message.toByteArray(Charsets.UTF_8)
                when (session.transport) {
                    SipTransport.UDP -> {
                        val addr = InetAddress.getByName(session.host)
                        session.udpSocket?.send(DatagramPacket(bytes, bytes.size, addr, session.port))
                    }
                    SipTransport.TCP, SipTransport.TLS -> {
                        val out: OutputStream = session.tcpSocket?.getOutputStream() ?: return@runCatching false
                        out.write(bytes)
                        out.flush()
                    }
                }
                true
            }.onFailure {
                RedactingLogger.w("SipEngine", "Send SIP packet failed: ${it.message}")
            }.getOrDefault(false)
        }

    private suspend fun receiveRaw(session: SipTransportSession, buffer: ByteArray): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                when (session.transport) {
                    SipTransport.UDP -> {
                        val dp = DatagramPacket(buffer, buffer.size)
                        session.udpSocket?.receive(dp)
                        String(buffer, 0, dp.length, Charsets.UTF_8)
                    }
                    SipTransport.TCP, SipTransport.TLS -> {
                        val input = BufferedInputStream(session.tcpSocket?.getInputStream() ?: return@runCatching null)
                        val count = input.read(buffer)
                        if (count > 0) String(buffer, 0, count, Charsets.UTF_8) else null
                    }
                }
            }.getOrNull()
        }

    private fun closeTransportSession(accountId: Long) {
        val old = sessions.remove(accountId) ?: return
        old.listenerJob?.cancel()
        old.keepAliveJob?.cancel()
        runCatching { old.udpSocket?.close() }
        runCatching { old.tcpSocket?.close() }
    }

    private fun updateStatus(
        accountId: Long,
        state: SipRegistrationState,
        detail: String,
        rttMs: Int? = null,
        mappedIp: String? = null
    ) {
        val current = _accountStatuses.value.toMutableMap()
        current[accountId] = SipRuntimeStatus(
            accountId = accountId,
            state = state,
            statusDetail = detail,
            lastRttMs = rttMs,
            publicMappedAddress = mappedIp
        )
        _accountStatuses.value = current
    }

    private fun discoverLocalIpv4Address(): String {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                ?.hostAddress
        }.getOrNull() ?: "127.0.0.1"
    }
}
