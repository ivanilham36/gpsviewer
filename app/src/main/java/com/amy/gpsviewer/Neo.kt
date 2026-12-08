package com.amy.gpsviewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object NeoColors {
    val Paper = Color(0xFFFBF8F3)
    val Ink = Color(0xFF0A0A0A)
    val Yellow = Color(0xFFFFD21F)
    val Pink = Color(0xFFF2476A)
    val Purple = Color(0xFF7B61F2)
    val Green = Color(0xFF3EC73E)
    val Lime = Color(0xFF9BD520)
    val Sand = Color(0xFFFBDD9A)
    val Gray = Color(0xFF9B9B9B)
    val Muted = Color(0xFF6B6B6B)
}

/** Kotak neo-brutal: border tebal + bayangan keras. Saat ditekan, kotak "turun" menutupi bayangannya. */
@Composable
fun NeoSurface(
    modifier: Modifier = Modifier,
    color: Color = NeoColors.Paper,
    radius: Dp = 16.dp,
    shadow: Dp = 5.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(radius)
    val shift = if (pressed) shadow else 0.dp
    val sh = if (pressed) 0.dp else shadow
    Box(
        modifier
            .padding(end = shadow, bottom = shadow)
            .offset(shift, shift)
            .drawBehind {
                val s = sh.toPx()
                drawRoundRect(
                    color = NeoColors.Ink,
                    topLeft = Offset(s, s),
                    size = size,
                    cornerRadius = CornerRadius(radius.toPx()),
                )
            }
            .background(color, shape)
            .border(3.dp, NeoColors.Ink, shape)
            .clip(shape)
            .then(
                if (onClick != null)
                    Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier
            ),
        content = content,
    )
}

@Composable
fun NeoIconButton(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    color: Color = NeoColors.Paper,
    onClick: () -> Unit,
) {
    NeoSurface(modifier.size(56.dp), color = color, radius = 14.dp, shadow = 4.dp, onClick = onClick) {
        Icon(icon, null, tint = NeoColors.Ink, modifier = Modifier.align(Alignment.Center).size(26.dp))
    }
}

@Composable
fun NeoButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    NeoSurface(modifier, color = color, radius = 14.dp, shadow = 4.dp, onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = NeoColors.Ink, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = NeoColors.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

@Composable
fun NeoSearchField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    leading: ImageVector,
    onPaste: () -> Unit,
    modifier: Modifier = Modifier,
    onSubmit: () -> Unit = {},
) {
    NeoSurface(modifier, radius = 14.dp, shadow = 4.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(leading, null, tint = NeoColors.Ink, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                textStyle = TextStyle(color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(NeoColors.Ink),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            Text(placeholder, color = NeoColors.Muted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        }
                        inner()
                    }
                },
            )
            Icon(
                Icons.Filled.ContentPaste, "Tempel", tint = NeoColors.Ink,
                modifier = Modifier.size(22.dp).clickable { onPaste() },
            )
        }
    }
}

/** Kolom isian teks neo-brutal (untuk nama WiFi, sandi, dll). */
@Composable
fun NeoField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
) {
    NeoSurface(modifier, radius = 12.dp, shadow = 3.dp) {
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None,
            textStyle = TextStyle(color = NeoColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(NeoColors.Ink),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(placeholder, color = NeoColors.Muted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                    inner()
                }
            },
        )
    }
}

/** Kartu ala folder: tab berwarna di atas, kotak ikon, teks kecil, judul tebal. */
@Composable
fun FolderCard(
    title: String,
    sub: String,
    color: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val tabShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
    val boxShape = RoundedCornerShape(10.dp)
    Box(modifier) {
        Box(
            Modifier
                .padding(start = 14.dp)
                .width(64.dp)
                .height(30.dp)
                .background(color, tabShape)
                .border(3.dp, NeoColors.Ink, tabShape)
        )
        NeoSurface(Modifier.padding(top = 20.dp).fillMaxWidth(), onClick = onClick) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier.size(54.dp).background(color, boxShape).border(3.dp, NeoColors.Ink, boxShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, null, tint = NeoColors.Ink, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(sub, color = NeoColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        if (badge != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                badge,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier
                                    .background(NeoColors.Pink, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(title, color = NeoColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
