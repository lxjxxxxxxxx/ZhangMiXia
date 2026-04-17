package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.PasswordGenerator

@Composable
fun PasswordStrengthIndicator(password: String, modifier: Modifier = Modifier) {
    val strength = PasswordGenerator.calculateStrength(password)

    val color = when (strength) {
        PasswordGenerator.PasswordStrength.WEAK -> Color.Red
        PasswordGenerator.PasswordStrength.MEDIUM -> Color(0xFFFFA000)
        PasswordGenerator.PasswordStrength.STRONG -> Color(0xFF4CAF50)
    }

    val text = when (strength) {
        PasswordGenerator.PasswordStrength.WEAK -> "弱"
        PasswordGenerator.PasswordStrength.MEDIUM -> "中"
        PasswordGenerator.PasswordStrength.STRONG -> "强"
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = color
        )
    }
}
