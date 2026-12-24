package io.github.toyota32k.compose.dialog.sample

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import io.github.toyota32k.compose.dialog.UtComposeDialogHost
import io.github.toyota32k.compose.dialog.UtComposeTask
import io.github.toyota32k.compose.dialog.requestPermission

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

/**
 * この画面にも UtComposeDialogHost があるので、開くと前面のホストが替わる。
 * それでも、[Contract] を使って launchForResult で開いた側は結果を受け取れる。
 */
class SubActivity : ComponentActivity() {
    /** 入力：onCreate でカメラの権限を要求するか。出力：「結果を返して閉じる」なら文字列、それ以外は null */
    class Contract : ActivityResultContract<Boolean, String?>() {
        override fun createIntent(context: Context, input: Boolean): Intent =
            Intent(context, SubActivity::class.java).putExtra(KEY_PERMISSION, input)

        override fun parseResult(resultCode: Int, intent: Intent?): String? =
            if (resultCode == RESULT_OK) intent?.getStringExtra(KEY_RESULT) else null
    }

    companion object {
        private const val KEY_PERMISSION = "permission"
        private const val KEY_RESULT = "result"

        fun setResult(activity: Activity, result: String) {
            activity.setResult(RESULT_OK, Intent().putExtra(KEY_RESULT, result))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent.getBooleanExtra(KEY_PERMISSION, false)) {
            // onCreate の時点では、まだ呼び出し元が前面のホスト。この画面が前面に来てから起動される
            UtComposeTask.launch("permissionOnCreate") {
                SampleLog.add("permission on onCreate: ${requestPermission(Manifest.permission.CAMERA)}")
            }
        }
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
