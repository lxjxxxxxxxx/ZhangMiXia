package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.PasswordGenerator

@Composable
fun PasswordGeneratorDialog(
    initialPassword: String = "",
    onDismiss: () -> Unit,
    onPasswordSelected: (String) -> Unit
) {
    var length by remember { mutableIntStateOf(16) }
    var includeLowercase by remember { mutableStateOf(true) }
    var includeUppercase by remember { mutableStateOf(true) }
    var includeNumbers by remember { mutableStateOf(true) }
    var includeSymbols by remember { mutableStateOf(true) }
    var generatedPassword by remember { mutableStateOf(initialPassword) }

    val clipboardManager: ClipboardManager = LocalClipboardManager.current

    fun generate() {
        val options = PasswordGenerator.Options(
            length = length,
            includeLowercase = includeLowercase,
            includeUppercase = includeUppercase,
            includeNumbers = includeNumbers,
            includeSymbols = includeSymbols
        )
        generatedPassword = PasswordGenerator.generate(options)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("密码生成器") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = generatedPassword,
                    onValueChange = { generatedPassword = it },
                    label = { Text("生成的密码") },
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { generate() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "重新生成")
                            }
                            IconButton(onClick = {
                                clipboardManager.setText(AnnotatedString(generatedPassword))
                            }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "复制")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                PasswordStrengthIndicator(
                    password = generatedPassword,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text("密码长度: $length", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = length.toFloat(),
                    onValueChange = { length = it.toInt() },
                    valueRange = 8f..32f,
                    steps = 23
                )

                Spacer(modifier = Modifier.height(8.dp))

                OptionSwitch("小写字母 (a-z)", includeLowercase) { includeLowercase = it }
                OptionSwitch("大写字母 (A-Z)", includeUppercase) { includeUppercase = it }
                OptionSwitch("数字 (0-9)", includeNumbers) { includeNumbers = it }
                OptionSwitch("特殊符号 (!@#$...)", includeSymbols) { includeSymbols = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (generatedPassword.isNotEmpty()) {
                        onPasswordSelected(generatedPassword)
                    }
                }
            ) {
                Text("使用此密码")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun OptionSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
