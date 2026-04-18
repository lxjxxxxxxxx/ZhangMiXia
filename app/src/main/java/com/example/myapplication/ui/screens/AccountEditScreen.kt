package com.example.myapplication.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.Account
import com.example.myapplication.data.Category
import com.example.myapplication.ui.components.PasswordGeneratorDialog
import com.example.myapplication.ui.components.PasswordStrengthIndicator
import com.example.myapplication.viewmodel.PasswordManagerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountEditScreen(
    account: Account? = null,
    viewModel: PasswordManagerViewModel,
    onNavigateBack: () -> Unit,
    onSave: (Account) -> Unit,
    onManageCategories: () -> Unit = {}
) {
    val isEditing = account != null
    val categories by viewModel.categories.collectAsState()
    val accounts by viewModel.accounts.collectAsState()

    var title by remember { mutableStateOf(account?.title ?: "") }
    var username by remember { mutableStateOf(account?.username ?: "") }
    var password by remember { mutableStateOf(account?.password ?: "") }
    var website by remember { mutableStateOf(account?.website ?: "") }
    var notes by remember { mutableStateOf(account?.notes ?: "") }
    var selectedCategoryId by remember { mutableStateOf(account?.categoryId ?: Category.DEFAULT_CATEGORY_ID) }
    var showPasswordGenerator by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    var categoryExpanded by remember { mutableStateOf(false) }

    val selectedCategory = categories.find { it.id == selectedCategoryId }
    val usernameSuggestions = remember(username, accounts, account?.id) {
        val query = username.trim()
        if (query.isBlank()) {
            emptyList()
        } else {
            accounts.asSequence()
                .filter { it.id != account?.id }
                .map { it.username.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .filter {
                    it.startsWith(query, ignoreCase = true) &&
                        !it.equals(query, ignoreCase = true)
                }
                .take(5)
                .toList()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEditing) "编辑账号" else "添加账号") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onManageCategories) {
                        Icon(Icons.Default.Settings, contentDescription = "管理分类")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        floatingActionButton = {
            val canSave = title.isNotBlank() && username.isNotBlank() && password.isNotBlank()
            FloatingActionButton(
                onClick = {
                    if (canSave) {
                        val newAccount = account?.copy(
                            title = title,
                            username = username.trim(),
                            password = password,
                            website = website,
                            notes = notes,
                            categoryId = selectedCategoryId,
                            updatedAt = System.currentTimeMillis()
                        ) ?: Account(
                            title = title,
                            username = username.trim(),
                            password = password,
                            website = website,
                            notes = notes,
                            categoryId = selectedCategoryId
                        )
                        onSave(newAccount)
                    }
                }
            ) {
                Icon(Icons.Default.Done, contentDescription = "保存")
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("标题 *") },
                placeholder = { Text("例如：Gmail、微信") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            ExposedDropdownMenuBox(
                expanded = categoryExpanded,
                onExpandedChange = { categoryExpanded = it }
            ) {
                OutlinedTextField(
                    value = selectedCategory?.name ?: "默认分类",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("分类") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                )
                DropdownMenu(
                    expanded = categoryExpanded,
                    onDismissRequest = { categoryExpanded = false }
                ) {
                    categories.forEach { category ->
                        DropdownMenuItem(
                            text = { Text(category.name) },
                            onClick = {
                                selectedCategoryId = category.id
                                categoryExpanded = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("账号 / 邮箱 / 手机号 *") },
                placeholder = { Text("输入前几个字符即可复用常用账号") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (usernameSuggestions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "常用账号",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)
                        )
                        usernameSuggestions.forEach { suggestion ->
                            TextButton(
                                onClick = { username = suggestion },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = suggestion,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("密码 *") },
                visualTransformation = if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next
                ),
                trailingIcon = {
                    Row {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "隐藏密码" else "显示密码"
                            )
                        }
                        IconButton(onClick = { showPasswordGenerator = true }) {
                            Icon(Icons.Default.Refresh, contentDescription = "生成密码")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (password.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                PasswordStrengthIndicator(password = password)
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = website,
                onValueChange = { website = it },
                label = { Text("网站地址") },
                placeholder = { Text("https://...") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("备注") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showPasswordGenerator) {
        PasswordGeneratorDialog(
            initialPassword = password,
            onDismiss = { showPasswordGenerator = false },
            onPasswordSelected = {
                password = it
                showPasswordGenerator = false
            }
        )
    }
}
