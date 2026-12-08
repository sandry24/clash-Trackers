package com.killersparrow1.clashtrackers.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.killersparrow1.clashtrackers.core.festival.Question
import com.killersparrow1.clashtrackers.notify.festival.FestivalWishes
import com.killersparrow1.clashtrackers.notify.festival.WishProfileStore
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * Shows the Quick Clash Check-in when it is due: one question every few days, answered with one tap. It is checked each time
 * the app comes to the front. Until an answer is chosen the question stays, so closing the app loses nothing.
 */
@Composable
fun CheckInGate() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var question by remember { mutableStateOf<Question?>(null) }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            runCatching {
                FestivalWishes.onAppOpened(context.applicationContext)
                if (question == null) {
                    question = WishProfileStore(context.applicationContext).dueQuestion(
                        FestivalWishes.versionCode(context), System.currentTimeMillis(), LocalDate.now().toEpochDay(),
                    )
                }
            }
        }
    }
    question?.let { q ->
        CheckInDialog(q) { score ->
            question = null
            scope.launch {
                runCatching {
                    WishProfileStore(context.applicationContext).recordAnswer(
                        q.id, score, FestivalWishes.versionCode(context), System.currentTimeMillis(), LocalDate.now().toEpochDay(),
                    )
                }
            }
        }
    }
}

/** The card screen itself. It has no close button and ignores Back; only choosing an answer moves on. */
@Composable
fun CheckInDialog(question: Question, onAnswer: (Int) -> Unit) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val answers = remember(question.id) { question.answers.shuffled() }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Quick Clash Check-in", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                Text(question.prompt, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                answers.forEach { a ->
                    Card(
                        onClick = { onAnswer(a.score) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Text(a.text, Modifier.fillMaxWidth().padding(18.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
