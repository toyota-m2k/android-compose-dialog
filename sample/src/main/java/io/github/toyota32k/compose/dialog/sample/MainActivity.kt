package io.github.toyota32k.compose.dialog.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import io.github.toyota32k.compose.dialog.UtComposeDialogHost

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface {
                    UtComposeDialogHost {
                        SampleScreen("MainActivity", isSub = false)
                    }
                }
            }
        }
    }
}

class SubActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface {
                    UtComposeDialogHost {
                        SampleScreen("SubActivity", isSub = true) { finish() }
                    }
                }
            }
        }
    }
}
