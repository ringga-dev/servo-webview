package ngga.ring.servo_webview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ngga.ring.servo_webview.webview.ServoWebView
import ngga.ring.servo_webview.webview.rememberWebViewNavigator
import ngga.ring.servo_webview.webview.rememberWebViewState

@Composable
@Preview
fun App() {
    MaterialTheme {
        val state = rememberWebViewState("https://servo.org")
        val navigator = rememberWebViewNavigator()
        var addressInput by remember { mutableStateOf("https://servo.org") }

        LaunchedEffect(state.currentUrl) {
            state.currentUrl?.let { addressInput = it }
        }

        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .safeDrawingPadding()
                    .fillMaxSize(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TextButton(
                        onClick = { navigator.goBack() },
                        enabled = state.canGoBack,
                    ) {
                        Text("<")
                    }
                    TextButton(
                        onClick = { navigator.goForward() },
                        enabled = state.canGoForward,
                    ) {
                        Text(">")
                    }
                    TextButton(onClick = { navigator.reload() }) {
                        Text("Reload")
                    }
                    OutlinedTextField(
                        value = addressInput,
                        onValueChange = { addressInput = it },
                        singleLine = true,
                        label = { Text(state.engineName) },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val normalized = if (
                                addressInput.startsWith("http://") ||
                                addressInput.startsWith("https://")
                            ) {
                                addressInput
                            } else {
                                "https://$addressInput"
                            }
                            navigator.loadUrl(normalized)
                        },
                    ) {
                        Text("Go")
                    }
                }

                if (state.isLoading) {
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    ServoWebView(
                        state = state,
                        navigator = navigator,
                        modifier = Modifier.fillMaxSize(),
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(16.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp),
                    ) {
                        Text(
                            text = state.engineName,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
