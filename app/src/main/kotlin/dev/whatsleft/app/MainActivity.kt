package dev.whatsleft.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { EmptyMap() }
    }
}

/** Shows the app installs and runs. W-09 replaces it with the raid screen. */
@Composable
private fun EmptyMap() {
    Box(
        modifier = Modifier.fillMaxSize().background(colorResource(R.color.paper)),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = stringResource(R.string.empty_map),
            style = TextStyle(color = colorResource(R.color.ink), fontSize = 18.sp, fontFamily = FontFamily.Serif),
        )
    }
}
