package app.multidrive.lock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** Takes one PIN, password or pattern and hands it to [onDone]. */
@Composable
fun SecretEntry(method: LockMethod, button: String, enabled: Boolean = true, onDone: (String) -> Unit) {
    if (method == LockMethod.Pattern) {
        PatternPad(enabled) { onDone(it) }
        return
    }
    var text by remember(method) { mutableStateOf("") }
    fun submit() {
        if (!enabled || text.isEmpty()) return
        onDone(text)
        text = ""
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { new -> text = if (method == LockMethod.Pin) new.filter { it in '0'..'9' }.take(12) else new },
            label = { Text(method.label) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (method == LockMethod.Pin) KeyboardType.NumberPassword else KeyboardType.Password,
                imeAction = ImeAction.Done,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        Button(onClick = ::submit, enabled = enabled && text.isNotEmpty()) { Text(button) }
    }
}

/** A 3×3 grid; drag across the dots to draw. */
@Composable
private fun PatternPad(enabled: Boolean, onDone: (String) -> Unit) {
    var path by remember { mutableStateOf(emptyList<Int>()) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    val done by rememberUpdatedState(onDone)
    val active = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.outline
    Canvas(
        Modifier
            .size(264.dp)
            .semantics { contentDescription = "Pattern grid" }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val cell = size.width / 3f
                fun touch(at: Offset) {
                    finger = at
                    for (dot in 0..8) {
                        val centre = Offset((dot % 3 + 0.5f) * cell, (dot / 3 + 0.5f) * cell)
                        if ((at - centre).getDistance() < cell * 0.32f) path = extendPattern(path, dot)
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    path = emptyList()
                    touch(down.position)
                    val lifted = drag(down.id) {
                        it.consume()
                        // A quick swipe arrives in batches; the earlier points cross dots too.
                        it.historical.forEach { past -> touch(past.position) }
                        touch(it.position)
                    }
                    if (lifted && path.isNotEmpty()) done(path.joinToString(""))
                    path = emptyList()
                    finger = null
                }
            },
    ) {
        val cell = size.width / 3f
        fun centre(dot: Int) = Offset((dot % 3 + 0.5f) * cell, (dot / 3 + 0.5f) * cell)
        val points = path.map(::centre) + listOfNotNull(finger.takeIf { path.isNotEmpty() })
        points.zipWithNext().forEach { (from, to) ->
            drawLine(active, from, to, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        }
        for (dot in 0..8) {
            drawCircle(if (dot in path) active else idle, (if (dot in path) 12.dp else 8.dp).toPx(), centre(dot))
        }
    }
}
