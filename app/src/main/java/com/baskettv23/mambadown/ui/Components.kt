package com.baskettv23.mambadown.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baskettv23.mambadown.G
import com.baskettv23.mambadown.core.tr

object C {
    val Bg = Color(0xFF0B0B0B)
    val Card = Color(0xFF121212)
    val Field = Color(0xFF1B1B1B)
    val Orange = Color(0xFFF5A524)
    val Green = Color(0xFF9BD35A)
    val Text = Color(0xFFEDEDED)
    val Muted = Color(0xFF8C8C8C)
    val Red = Color(0xFFE5534B)
    val Line = Color(0xFF2A2A2A)
}

val Mono = FontFamily.Monospace

fun toast(msg: String) = Toast.makeText(G.ctx, msg, Toast.LENGTH_SHORT).show()

fun fmtBytes(b: Long): String {
    if (b < 0) return "?"
    val u = listOf("B", "KB", "MB", "GB", "TB")
    var v = b.toDouble(); var i = 0
    while (v >= 1024 && i < u.size - 1) { v /= 1024; i++ }
    return if (i == 0) "$b B" else "%.1f %s".format(v, u[i])
}

@Composable
fun MonoLabel(text: String, color: Color = C.Muted, size: TextUnit = 13.sp, spacing: TextUnit = 2.sp, modifier: Modifier = Modifier) {
    Text(text, color = color, fontFamily = Mono, fontSize = size, letterSpacing = spacing, modifier = modifier)
}

@Composable
fun Header(title: String, subtitle: String? = null) {
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 12.dp)) {
        Text(title, color = C.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = C.Muted, fontSize = 17.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun Section(
    label: String,
    icon: ImageVector? = null,
    tint: Color = C.Green,
    trailing: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth()
            .clip(RoundedCornerShape(18.dp)).background(C.Card).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
            MonoLabel(label.uppercase(), color = C.Text.copy(alpha = 0.85f), size = 14.sp, spacing = 3.sp, modifier = Modifier.weight(1f))
            trailing()
        }
        content()
    }
}

@Composable
fun Input(
    value: String, onChange: (String) -> Unit, placeholder: String,
    password: Boolean = false, singleLine: Boolean = true, onDone: (() -> Unit)? = null,
) {
    TextField(
        value = value, onValueChange = onChange,
        placeholder = { Text(placeholder, color = C.Muted) },
        singleLine = singleLine,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(imeAction = if (onDone != null) ImeAction.Search else ImeAction.Default),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onDone?.invoke() }),
        shape = RoundedCornerShape(14.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = C.Field, unfocusedContainerColor = C.Field,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = C.Text, unfocusedTextColor = C.Text, cursorColor = C.Orange,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun Btn(text: String, icon: ImageVector? = null, filled: Boolean = false, enabled: Boolean = true, color: Color = C.Text, onClick: () -> Unit) {
    if (filled) {
        Button(
            onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = C.Field, contentColor = C.Text),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            if (icon != null) { Icon(icon, null); Spacer(Modifier.width(10.dp)) }
            Text(text, fontSize = 18.sp)
        }
    } else {
        TextButton(onClick = onClick, enabled = enabled) {
            if (icon != null) { Icon(icon, null, tint = color.copy(alpha = 0.8f)); Spacer(Modifier.width(8.dp)) }
            Text(text, color = color.copy(alpha = if (enabled) 0.9f else 0.4f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) C.Orange else C.Field)
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp)
    ) { Text(text, color = if (selected) Color.Black else C.Text, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun FilterChipMono(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color(0xFF2E2E2E) else C.Bg)
            .border(1.dp, if (selected) C.Muted else C.Line, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)
    ) { MonoLabel(text, color = if (selected) C.Text else C.Muted, size = 14.sp) }
}

@Composable
fun Badge(text: String, color: Color, icon: ImageVector? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = C.Muted, fontSize = 16.sp, modifier = Modifier.weight(0.42f))
        MonoLabel(value, color = C.Text, size = 14.sp, spacing = 1.sp, modifier = Modifier.weight(0.58f))
    }
}

@Composable
fun Toggle(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = C.Muted, fontSize = 15.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = C.Orange, checkedThumbColor = Color.Black, uncheckedTrackColor = C.Field, uncheckedThumbColor = C.Muted, uncheckedBorderColor = C.Line),
        )
    }
}

/** Selector de cuenta debrid cuando hay más de una vinculada. */
class ProviderPicker { var pending by mutableStateOf<((String) -> Unit)?>(null) }

@Composable
fun rememberPicker(): ProviderPicker {
    val p = remember { ProviderPicker() }
    val cb = p.pending
    if (cb != null) {
        AlertDialog(
            onDismissRequest = { p.pending = null },
            containerColor = C.Card,
            title = { Text(tr("¿Con qué cuenta?", "Which account?"), color = C.Text) },
            text = {
                Column {
                    G.linked().forEach { d ->
                        TextButton(onClick = { p.pending = null; cb(d.id) }) { Text(d.name, color = C.Orange, fontSize = 18.sp) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { p.pending = null }) { Text(tr("Cancelar", "Cancel"), color = C.Muted) } },
        )
    }
    return p
}

fun ProviderPicker.pick(onPick: (String) -> Unit) {
    val l = G.linked()
    when (l.size) {
        0 -> toast(tr("Vincula TorBox o Real-Debrid en Ajustes", "Link TorBox or Real-Debrid in Settings"))
        1 -> onPick(l[0].id)
        else -> pending = onPick
    }
}
