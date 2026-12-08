package xyz.prognoslabs.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.prognoslabs.app.data.VoiceOrder
import xyz.prognoslabs.app.data.vocabFor

/**
 * Voice trading screens, built on the approved light and dark
 * designs: ivory, black, lime, the real logo nowhere faked. The mic is
 * tap-to-talk only; the app never listens unless the mic is pressed.
 *
 * v1.1.16: the voice is a full-screen call view, not a bottom sheet.
 * One mic entry point opens a call screen: the real logo at the top,
 * one big lime mic circle with waveform bars and "Listening..."
 * under it, your words as a bubble on the right as you speak, the
 * app's read-back as a bubble on the left, "Say yes or no" by voice,
 * and one red hang-up button at the bottom. No other buttons, no
 * floating button, no example hints, no paragraphs, no loading
 * state: the speech model ships inside the APK, so listening starts
 * at once. An order placed by voice executes visibly inside the
 * call view: the order card, a spinner while it places, then the
 * filled state. The voice history page is gone (22 Nov):
 * there is no history screen and no button leading to one. The
 * history itself still lives only on the phone, in the local store.
 */

// ---- Mic button ----

/** The one voice entry point: a small mic icon in the top bar of
 * every screen, the same size and shape as the other header
 * buttons (theme, bell, avatar). v1.1.15: the old 64dp lime
 * floating button sat over every screen and covered content (the
 * voice toggle in Settings, the BTC row percentage in Markets,
 * the Transactions text in Wallet). A header button never
 * overlaps anything: it lives in the header row, in the layout,
 * on every screen. Tapping it opens the same voice sheet. */
@Composable
fun VoiceMicHeaderButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (micScale, micSource) = rememberPressScale()
    Box(
        modifier = modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClickLabel = "Voice trading", interactionSource = micSource, indication = null) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .border(1.dp, appColors().border, RoundedCornerShape(20.dp))
                .graphicsLayer(scaleX = micScale, scaleY = micScale),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Mic,
                contentDescription = "Voice trading",
                tint = appColors().ink,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ---- Call view (hosted once, above every screen) ----

/**
 * The voice call: a full-screen call view, exactly as the approved
 * mockups. The real logo at the top, one big lime mic circle with
 * waveform bars and "Listening..." under it, your words as a bubble
 * on the right as you speak, the app's read-back as a bubble on the
 * left, "Say yes or no" by voice, and one red hang-up button at
 * the bottom. No other buttons, no floating button, no example
 * hints, no paragraphs, no loading state. The back button hangs up
 * too. An order placed by voice executes inside the call view: the
 * order card, a spinner while it places, then the filled state.
 */
@Composable
fun VoiceSheetHost(vm: AppViewModel) {
    val sheet by vm.voiceSheet.collectAsState()
    val listeningText by vm.voiceListeningText.collectAsState()
    val confirmListening by vm.confirmListening.collectAsState()
    val audioLevel by vm.voiceAudioLevel.collectAsState()
    val voiceLanguage by vm.voiceLanguage.collectAsState()
    val current = sheet ?: return
    val c = appColors()
    // Back never dismisses mid-execution: the order finishes
    // inside the call view first.
    BackHandler(enabled = current !is VoiceSheet.Executing) { vm.hangUpVoice() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(40.dp))
            LogoImage(48)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(24.dp))
                    when (current) {
                        is VoiceSheet.Listening -> VoiceListeningContent(
                            text = listeningText,
                            audioLevel = audioLevel,
                            onMicTap = { vm.sendVoiceNow() }
                        )
                        is VoiceSheet.Processing -> VoiceProcessingContent(
                            stillWorking = current.stillWorking,
                            previousText = current.previousText,
                            listeningText = listeningText,
                            processingLine = vocabFor(voiceLanguage).processingLine,
                            stillWorkingLine = vocabFor(voiceLanguage).stillWorkingLine
                        )
                        is VoiceSheet.Conversation -> VoiceConversationContent(
                            text = current.text,
                            listeningText = listeningText,
                            audioLevel = audioLevel,
                            card = current.card,
                            onMicTap = { vm.sendVoiceNow() }
                        )
                        is VoiceSheet.Confirm -> VoiceConfirmContent(
                            order = current.order,
                            tradingReady = current.tradingReady,
                            confirmListening = confirmListening,
                            listeningText = listeningText,
                            note = current.note,
                            contextLines = current.contextLines,
                            audioLevel = audioLevel,
                            onMicTap = { vm.sendVoiceNow() }
                        )
                        is VoiceSheet.Executing -> VoiceExecutingContent(
                            order = current.order
                        )
                        is VoiceSheet.Executed -> VoiceExecutedContent(
                            order = current.order,
                            success = current.success,
                            message = current.message,
                            fillConfirmed = current.fillConfirmed
                        )
                        is VoiceSheet.Message -> VoiceMessageContent(
                            text = current.text,
                            isError = current.isError
                        )
                        is VoiceSheet.Unavailable -> VoiceMessageContent(
                            text = "Voice is not available on this device. The tap buttons still work.",
                            isError = false
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
            // Hang up: the call ends, and so does the session.
            // Not while an order is placing: the execution
            // finishes inside the call view first.
            if (current !is VoiceSheet.Executing) {
                VoiceCallHangUp(onHangUp = { vm.hangUpVoice() })
            }
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

/** The one button on the call screen, kept as its own piece so
 * the layout above stays readable. */
@Composable
private fun VoiceCallHangUp(onHangUp: () -> Unit) {
    val c = appColors()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Hang up") { onHangUp() }
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(AskRed, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.CallEnd,
                contentDescription = "End call",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text("Hang up", fontSize = 14.sp, color = c.grey)
    }
}

/** The big mic: the centre of the call screen. It pulses while
 * the call is live. v1.1.52: while a listen is live, tapping it
 * sends the words now (tap-to-send); it never confirms anything
 * by itself. */
@Composable
private fun VoiceCallMicBlock(audioLevel: Float = 0f, onMicTap: (() -> Unit)? = null) {
    val c = appColors()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val transition = rememberInfiniteTransition(label = "voiceMic")
        val pulse by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "voiceMicPulse"
        )
        // The pulse scales the drawing only: the layout box stays
        // 120dp, so nothing under the mic ever moves.
        Box(
            modifier = Modifier
                .size(120.dp)
                .graphicsLayer(scaleX = pulse, scaleY = pulse)
                .background(Lime, CircleShape)
                .then(
                    if (onMicTap != null) {
                        Modifier.clickable(role = Role.Button, onClickLabel = "Send now") { onMicTap() }
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Mic,
                contentDescription = null,
                tint = Color(0xFF111111),
                modifier = Modifier.size(48.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        VoiceWaveform(audioLevel)
        Spacer(modifier = Modifier.height(12.dp))
        Text("Listening...", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = c.ink)
    }
}

/** The waveform under the mic, driven by the real microphone level:
 *  flat in silence, taller with the voice. The bars tell the truth. */
@Composable
private fun VoiceWaveform(audioLevel: Float) {
    val c = appColors()
    val factors = listOf(0.45f, 0.75f, 1f, 0.65f, 0.95f, 0.55f, 0.8f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(24.dp)
    ) {
        for (i in 0 until 7) {
            val target = 6f + audioLevel.coerceIn(0f, 1f) * 16f * factors[i]
            val h by animateFloatAsState(
                targetValue = target,
                animationSpec = tween(120),
                label = "voiceWaveBar$i"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(h.dp)
                    .background(
                        if (audioLevel > 0.02f) {
                            if (i % 2 == 0) c.ink else Lime
                        } else {
                            c.grey2
                        },
                        RoundedCornerShape(2.dp)
                    )
            )
        }
    }
}

/** Your words, as you speak them: a bubble on the right. The last
 * word heard sits on a lime chip, so the bubble grows word by word
 * while you talk. */
@Composable
private fun UserBubble(text: String) {
    val c = appColors()
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Text("YOU", fontSize = 12.sp, fontFamily = PrognosMonoFamily, color = c.grey)
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .background(c.surface, RoundedCornerShape(16.dp))
                .border(1.dp, c.border, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = buildAnnotatedString {
                    val words = text.trim().split(Regex("\\s+"))
                    words.forEachIndexed { i, w ->
                        if (i > 0) append(" ")
                        if (i == words.lastIndex) {
                            withStyle(SpanStyle(background = Lime, color = Color(0xFF111111))) {
                                append(w)
                            }
                        } else {
                            append(w)
                        }
                    }
                },
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = c.ink
            )
        }
    }
}

/** The app's words: a bubble on the left. Black with ivory text
 * in light, lime with black text in dark, as the mockups draw it. */
@Composable
private fun AppBubble(text: String) {
    val c = appColors()
    val dark = c.isDark
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start
    ) {
        Text("PROGNOS LABS", fontSize = 12.sp, fontFamily = PrognosMonoFamily, color = c.grey)
        Spacer(modifier = Modifier.height(4.dp))
        BoxWithConstraints {
            Box(
                modifier = Modifier
                    .widthIn(max = maxWidth * 0.85f)
                    .background(
                        if (dark) Lime else Color(0xFF111111),
                        RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (dark) Color(0xFF111111) else Color(0xFFF5F2EB)
                )
            }
        }
    }
}

@Composable
private fun VoiceListeningContent(text: String, audioLevel: Float = 0f, onMicTap: (() -> Unit)? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        VoiceCallMicBlock(audioLevel, onMicTap)
        if (text.isNotBlank()) {
            Spacer(modifier = Modifier.height(20.dp))
            UserBubble(text)
        }
    }
}

/**
 * v1.1.52: capture ended and transcription is running. The mic
 * settles (no pulse, flat waveform), a spinner turns, and one
 * short line says the app is working, in the voice language.
 * The heard words show when there are any; a held conversational
 * answer stays above while its follow-up transcribes. At five
 * seconds the line changes to the still-working note.
 */
@Composable
private fun VoiceProcessingContent(
    stillWorking: Boolean,
    previousText: String?,
    listeningText: String,
    processingLine: String,
    stillWorkingLine: String
) {
    val c = appColors()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .background(Lime, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Mic,
                contentDescription = null,
                tint = Color(0xFF111111),
                modifier = Modifier.size(48.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        VoiceWaveform(0f)
        Spacer(modifier = Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = c.ink, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                if (stillWorking) stillWorkingLine else processingLine,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = c.ink
            )
        }
        if (previousText != null) {
            Spacer(modifier = Modifier.height(20.dp))
            AppBubble(previousText)
        }
        if (listeningText.isNotBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            UserBubble(listeningText)
        }
    }
}

/**
 * v1.1.52: the big number above a balance or price answer: the
 * amount or the price at a glance, the full sentence below it
 * in the app bubble.
 */
@Composable
private fun VoiceAnswerCard(card: AnswerCard) {
    val c = appColors()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = c.surface),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (card) {
                is AnswerCard.Balance -> Text(
                    card.amountText,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = c.ink,
                    textAlign = TextAlign.Center
                )
                is AnswerCard.Price -> {
                    Text(
                        card.label,
                        fontSize = 13.sp,
                        fontFamily = PrognosMonoFamily,
                        color = c.grey,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        card.priceText,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = c.ink,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

/**
 * A conversational answer: the answer shows in the app bubble,
 * and the recognizer is still listening for the follow-up, so the
 * user speaks again without tapping the mic. The partial words
 * show as they come in, same as the listening view.
 */
@Composable
private fun VoiceConversationContent(
    text: String,
    listeningText: String,
    audioLevel: Float = 0f,
    card: AnswerCard? = null,
    onMicTap: (() -> Unit)? = null
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        VoiceCallMicBlock(audioLevel, onMicTap)
        Spacer(modifier = Modifier.height(20.dp))
        if (card != null) {
            VoiceAnswerCard(card)
            Spacer(modifier = Modifier.height(12.dp))
        }
        AppBubble(text)
        if (listeningText.isNotBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            UserBubble(listeningText)
        }
    }
}

/**
 * v1.1.16: the read-back is a call-screen exchange, not a card with
 * buttons. The order you spoke shows in your bubble, the read-back
 * in the app bubble, and "Say yes or no" underneath. There are no
 * Confirm or Cancel buttons: you answer out loud, and the card is
 * already listening. Hang up to cancel. Trading is closed, so a
 * yes says so plainly instead of placing anything.
 */
@Composable
private fun VoiceConfirmContent(
    order: VoiceOrder,
    tradingReady: Boolean,
    confirmListening: Boolean,
    listeningText: String,
    note: String? = null,
    contextLines: List<String> = emptyList(),
    audioLevel: Float = 0f,
    onMicTap: (() -> Unit)? = null
) {
    val c = appColors()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (confirmListening) {
            // v1.1.52: the mic tap sends the spoken yes or no
            // now. It confirms nothing by itself: the answer is
            // still spoken, and the biometric gate still follows
            // a yes (v1.1.16 voice-only confirm stands).
            VoiceCallMicBlock(audioLevel, onMicTap)
            Spacer(modifier = Modifier.height(20.dp))
        }
        if (listeningText.isNotBlank()) {
            UserBubble(listeningText)
            Spacer(modifier = Modifier.height(12.dp))
        }
        // The confirm lines answer in the language the order was
        // spoken in, so a Yoruba order never gets an English reply.
        // The say-yes line only shows when trading can actually
        // happen; otherwise the link instruction is the primary line.
        val confirmVocab = vocabFor(order.language)
        AppBubble(
            if (tradingReady) "${order.readback}. ${confirmVocab.sayYesToTrade}"
            else order.readback
        )
        // Price, estimated shares and balance in one card under the
        // read-back, in ink, so the decision facts stand out from
        // the hints and the spoken yes is an informed one.
        if (contextLines.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = c.surface),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, c.border),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    for (line in contextLines) {
                        Text(
                            line,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        )
                    }
                }
            }
        }
        if (tradingReady) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(confirmVocab.sayYesOrNo, fontSize = 14.sp, color = c.grey)
        } else {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                confirmVocab.linkWalletFirst,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                textAlign = TextAlign.Center
            )
        }
        if (note != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(note, fontSize = 13.sp, color = c.grey, textAlign = TextAlign.Center)
        }
    }
}

/**
 * v1.1.14: the order placing, visibly inside the call view. The
 * order card stays on screen with a spinner while the same
 * placeOrder the tap buttons use runs. The call view never closes
 * mid-execution.
 */
@Composable
private fun VoiceExecutingContent(order: VoiceOrder) {
    val c = appColors()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Placing your order", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = c.ink)
        Spacer(modifier = Modifier.height(8.dp))
        Text(order.readback, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(16.dp))
        CircularProgressIndicator(color = c.ink, modifier = Modifier.size(28.dp))
    }
}

/**
 * v1.1.14: the filled state, still inside the call view. A lime
 * check and the result in plain words. Hanging up closes the call
 * view; there is no Done button on it.
 */
@Composable
private fun VoiceExecutedContent(
    order: VoiceOrder,
    success: Boolean,
    message: String,
    fillConfirmed: Boolean = false
) {
    val c = appColors()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(if (success) Lime else c.askTint, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (success) Icons.Filled.Check else Icons.Filled.Close,
                contentDescription = null,
                tint = if (success) Color(0xFF111111) else c.ask,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            when {
                success && fillConfirmed -> "Order filled"
                success -> "Order accepted"
                else -> "Order not placed"
            },
            fontSize = 19.sp,
            fontWeight = FontWeight.ExtraBold,
            color = c.ink
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(order.readback, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.ink, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(4.dp))
        Text(message, fontSize = 14.sp, color = c.grey, textAlign = TextAlign.Center)
    }
}

@Composable
private fun VoiceMessageContent(text: String, isError: Boolean) {
    val c = appColors()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (isError) Icons.Filled.Close else Icons.Filled.Mic,
            contentDescription = null,
            tint = if (isError) c.ask else if (c.isDark) Lime else c.ink,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(text, fontSize = 16.sp, color = c.ink, modifier = Modifier.weight(1f))
    }
}
