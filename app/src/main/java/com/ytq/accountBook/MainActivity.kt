package com.ytq.accountBook

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ytq.accountBook.ui.navigation.AppRoot
import com.ytq.accountBook.ui.theme.AccountBookTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AccountBookTheme {
                AppRoot()
            }
        }
    }
}
