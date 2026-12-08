package com.bhullikakhta.app

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.MessageDigest

val Navy = Color(0xFF0B1F3A); val Emerald = Color(0xFF10B981); val Red = Color(0xFFD64545)
private val LightCs = lightColorScheme(primary = Navy, secondary = Emerald, background = Color(0xFFF5F7FA), surface = Color.White)
private val DarkCs = darkColorScheme(primary = Emerald, secondary = Emerald, background = Color(0xFF0B1220), surface = Color(0xFF111B2E))

@Composable fun BhulliTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) DarkCs else LightCs, content = content)

class Sec(c: Context) {
    private val p = c.getSharedPreferences("sec", 0)
    val isSetup get() = p.contains("pin")
    val bioOn get() = p.getBoolean("bio", false)
    val biz get() = p.getString("biz", "") ?: ""
    var lastBackup: Long
        get() = p.getLong("lastBackup", 0L)
        set(v) { p.edit().putLong("lastBackup", v).apply() }
    private fun h(pin: String, salt: String) = MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).joinToString("") { "%02x".format(it) }
    fun setup(name: String, pin: String, bio: Boolean) {
        val salt = uid(); p.edit().putString("salt", salt).putString("pin", h(pin, salt)).putBoolean("bio", bio).putString("biz", name).apply()
    }
    fun check(pin: String) = h(pin, p.getString("salt", "") ?: "") == p.getString("pin", "")
}

fun promptBio(a: FragmentActivity, onOk: () -> Unit) {
    if (BiometricManager.from(a).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS) return
    val bp = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { onOk() }
    })
    bp.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("BHULLI KA KHTA").setNegativeButtonText("Use PIN")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK).build())
}

@Composable fun Brand() {
    Image(painterResource(R.drawable.logo), "BHULLI KA KHTA", Modifier.fillMaxWidth().heightIn(max = 260.dp))
    Spacer(Modifier.height(16.dp))
}

@Composable fun SetupScreen(sec: Sec, done: () -> Unit) {
    var biz by remember { mutableStateOf("") }; var pin by remember { mutableStateOf("") }; var pin2 by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf(true) }; var err by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Navy).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.Center) {
        Brand()
        Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Owner setup / \u092E\u093E\u0932\u093F\u0915 \u0938\u0947\u091F\u0905\u092A", fontWeight = FontWeight.Bold)
            OutlinedTextField(biz, { biz = it }, label = { Text("Business name / \u0926\u0941\u0915\u093E\u0928 \u0915\u093E \u0928\u093E\u092E") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6) }, label = { Text("App PIN (4-6 digits)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pin2, { pin2 = it.filter(Char::isDigit).take(6) }, label = { Text("Confirm PIN") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) { Switch(bio, { bio = it }); Spacer(Modifier.width(8.dp)); Text("Biometric unlock") }
            if (err.isNotEmpty()) Text(err, color = Red)
            Button({
                when {
                    biz.isBlank() -> err = "Enter business name"
                    pin.length < 4 -> err = "PIN must be 4-6 digits"
                    pin != pin2 -> err = "PINs do not match"
                    else -> { sec.setup(biz.trim(), pin, bio); done() }
                }
            }, Modifier.fillMaxWidth()) { Text("Create account") }
        } }
    }
}

@Composable fun LockScreen(a: FragmentActivity, sec: Sec, unlock: () -> Unit) {
    var pin by remember { mutableStateOf("") }; var err by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (sec.bioOn) promptBio(a, unlock) }
    Column(Modifier.fillMaxSize().background(Navy).padding(24.dp), verticalArrangement = Arrangement.Center) {
        Brand()
        Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(6); err = false }, label = { Text("PIN") }, singleLine = true, isError = err,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
            if (err) Text("Wrong PIN", color = Red)
            Button({ if (sec.check(pin)) unlock() else { err = true; pin = "" } }, Modifier.fillMaxWidth()) { Text("Unlock / \u0916\u094B\u0932\u0947\u0902") }
            if (sec.bioOn) OutlinedButton({ promptBio(a, unlock) }, Modifier.fillMaxWidth()) { Text("Use biometric") }
        } }
    }
}
