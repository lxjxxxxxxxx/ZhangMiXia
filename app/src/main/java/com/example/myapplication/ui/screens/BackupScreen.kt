package com.example.myapplication.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.AccountRepository
import com.example.myapplication.data.RemoteBackupConfig
import com.example.myapplication.viewmodel.PasswordManagerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(
    viewModel: PasswordManagerViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val remoteConfig by viewModel.remoteBackupConfig.collectAsState()
    val backupUiState by viewModel.backupUiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var editableConfig by remember(remoteConfig) { mutableStateOf(remoteConfig) }
    var importConfirmation by remember { mutableStateOf("") }
    var showDirectoryDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            viewModel.exportDatabase(uri)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.prepareImport(uri)
            importConfirmation = ""
        }
    }

    LaunchedEffect(backupUiState.successMessage, backupUiState.errorMessage) {
        backupUiState.successMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBackupMessages()
        }
        backupUiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBackupMessages()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("备份与导入") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SectionCard(
                    title = "本地导出",
                    description = "将当前 SQLite 数据库导出到手机本地文件。"
                ) {
                    Button(
                        onClick = { exportLauncher.launch("password_manager_${System.currentTimeMillis()}.db") },
                        enabled = !backupUiState.isBusy
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Text("导出数据库", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            item {
                SectionCard(
                    title = "本地导入",
                    description = "仅允许导入严格匹配的 SQLite 数据库文件，导入后会覆盖当前数据库。"
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            enabled = !backupUiState.isBusy
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null)
                            Text("选择数据库文件", modifier = Modifier.padding(start = 8.dp))
                        }

                        backupUiState.pendingImport?.let { pending ->
                            Card {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(text = pending.fileName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "文件大小：${formatBytes(pending.fileSizeBytes)}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = pending.validationMessage,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    OutlinedTextField(
                                        value = importConfirmation,
                                        onValueChange = { importConfirmation = it },
                                        label = { Text("请输入 ${AccountRepository.IMPORT_CONFIRMATION_TEXT}") },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !backupUiState.isBusy
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Button(
                                            onClick = { viewModel.importDatabase(importConfirmation) },
                                            enabled = !backupUiState.isBusy
                                        ) {
                                            Text("导入并覆盖")
                                        }
                                        TextButton(
                                            onClick = {
                                                viewModel.clearPendingImport()
                                                importConfirmation = ""
                                            },
                                            enabled = !backupUiState.isBusy
                                        ) {
                                            Text("取消")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionCard(
                    title = "远程备份",
                    description = "当前仅支持通过 WebDAV 上传数据库文件。"
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("协议：WebDAV", style = MaterialTheme.typography.titleMedium)

                        OutlinedTextField(
                            value = editableConfig.host,
                            onValueChange = { editableConfig = editableConfig.copy(host = it) },
                            label = { Text("主机地址") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !backupUiState.isBusy
                        )
                        OutlinedTextField(
                            value = editableConfig.port,
                            onValueChange = { editableConfig = editableConfig.copy(port = it) },
                            label = { Text("端口") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !backupUiState.isBusy
                        )
                        ToggleRow(
                            label = "使用 HTTPS",
                            checked = editableConfig.webDavUseHttps,
                            onCheckedChange = {
                                editableConfig = editableConfig.copy(webDavUseHttps = it)
                            },
                            enabled = !backupUiState.isBusy
                        )
                        OutlinedTextField(
                            value = editableConfig.username,
                            onValueChange = { editableConfig = editableConfig.copy(username = it) },
                            label = { Text("用户名") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !backupUiState.isBusy
                        )
                        OutlinedTextField(
                            value = editableConfig.password,
                            onValueChange = { editableConfig = editableConfig.copy(password = it) },
                            label = { Text("密码") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !backupUiState.isBusy
                        )
                        OutlinedTextField(
                            value = editableConfig.remoteDirectory,
                            onValueChange = { editableConfig = editableConfig.copy(remoteDirectory = it) },
                            label = { Text("远程目录") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !backupUiState.isBusy
                        )
                        Button(
                            onClick = {
                                viewModel.selectRemoteDirectory(editableConfig.remoteDirectory)
                                viewModel.loadRemoteDirectories(editableConfig.remoteDirectory, editableConfig)
                                showDirectoryDialog = true
                            },
                            enabled = !backupUiState.isBusy
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Text("浏览远程目录", modifier = Modifier.padding(start = 8.dp))
                        }
                        OutlinedTextField(
                            value = editableConfig.fileName,
                            onValueChange = { editableConfig = editableConfig.copy(fileName = it) },
                            label = { Text("远程文件名") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !backupUiState.isBusy
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { viewModel.updateRemoteBackupConfig(editableConfig) },
                                enabled = !backupUiState.isBusy
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Text("保存配置", modifier = Modifier.padding(start = 8.dp))
                            }
                            Button(
                                onClick = { viewModel.saveAndUploadRemoteBackup(editableConfig) },
                                enabled = !backupUiState.isBusy
                            ) {
                                Icon(Icons.Default.CloudUpload, contentDescription = null)
                                Text("立即上传", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDirectoryDialog) {
        AlertDialog(
            onDismissRequest = {
                showDirectoryDialog = false
                viewModel.clearRemoteDirectoryBrowser()
            },
            title = { Text("选择远程目录") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("当前位置：/${backupUiState.remoteDirectoryPath}")
                    backupUiState.remoteDirectoryError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    val canGoParent = backupUiState.remoteDirectoryPath.isNotBlank()
                    if (backupUiState.remoteDirectories.isEmpty() &&
                        backupUiState.remoteDirectoryError == null &&
                        !canGoParent
                    ) {
                        Text("当前目录下没有可选子目录")
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (canGoParent) {
                                item {
                                    DirectoryRow(
                                        name = "..",
                                        onClick = {
                                            val parent = backupUiState.remoteDirectoryPath.substringBeforeLast('/', "")
                                            viewModel.selectRemoteDirectory(parent)
                                            viewModel.loadRemoteDirectories(parent, editableConfig)
                                        }
                                    )
                                }
                            }
                            items(backupUiState.remoteDirectories, key = { it.path }) { item ->
                                DirectoryRow(
                                    name = item.name,
                                    onClick = {
                                        viewModel.selectRemoteDirectory(item.path)
                                        viewModel.loadRemoteDirectories(item.path, editableConfig)
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editableConfig = editableConfig.copy(
                            remoteDirectory = backupUiState.remoteDirectoryPath
                        )
                        showDirectoryDialog = false
                        viewModel.clearRemoteDirectoryBrowser()
                    }
                ) {
                    Text("使用当前目录")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDirectoryDialog = false
                        viewModel.clearRemoteDirectoryBrowser()
                    }
                ) {
                    Text("关闭")
                }
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    description: String,
    content: @Composable () -> Unit
) {
    Card {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(text = description, style = MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun DirectoryRow(
    name: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.Folder, contentDescription = null)
        Text(name)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.1f MB", mb)
}
