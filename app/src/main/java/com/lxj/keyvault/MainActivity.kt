package com.lxj.keyvault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lxj.keyvault.data.AccountRepository
import com.lxj.keyvault.ui.screens.AccountDetailScreen
import com.lxj.keyvault.ui.screens.AccountEditScreen
import com.lxj.keyvault.ui.screens.AccountListScreen
import com.lxj.keyvault.ui.screens.BackupScreen
import com.lxj.keyvault.ui.screens.CategoryManageScreen
import com.lxj.keyvault.ui.theme.KeyVaultTheme
import com.lxj.keyvault.viewmodel.PasswordManagerViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val accountRepository = AccountRepository(this)

        setContent {
            KeyVaultTheme {
                val navController = rememberNavController()
                val viewModel: PasswordManagerViewModel = viewModel(
                    factory = PasswordManagerViewModel.Factory(accountRepository)
                )
                val categories by viewModel.categories.collectAsState()

                NavHost(
                    navController = navController,
                    startDestination = "list"
                ) {
                    composable("list") {
                        AccountListScreen(
                            viewModel = viewModel,
                            onAddAccount = { navController.navigate("edit") },
                            onEditAccount = { account ->
                                navController.navigate("edit/${account.id}")
                            },
                            onAccountDetail = { account ->
                                navController.navigate("detail/${account.id}")
                            },
                            onManageCategories = {
                                navController.navigate("categories")
                            },
                            onManageBackup = {
                                navController.navigate("backup")
                            }
                        )
                    }

                    composable("edit") {
                        AccountEditScreen(
                            account = null,
                            viewModel = viewModel,
                            onNavigateBack = { navController.popBackStack() },
                            onSave = { account ->
                                viewModel.addAccount(account)
                                navController.popBackStack()
                            },
                            onManageCategories = {
                                navController.navigate("categories")
                            }
                        )
                    }

                    composable(
                        "edit/{accountId}",
                        arguments = listOf(navArgument("accountId") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val accountId = backStackEntry.arguments?.getString("accountId")!!
                        val accounts by viewModel.accounts.collectAsState()
                        val account = accounts.find { it.id == accountId }

                        if (account != null) {
                            AccountEditScreen(
                                account = account,
                                viewModel = viewModel,
                                onNavigateBack = { navController.popBackStack() },
                                onSave = { updatedAccount ->
                                    viewModel.updateAccount(updatedAccount)
                                    navController.popBackStack()
                                },
                                onManageCategories = {
                                    navController.navigate("categories")
                                }
                            )
                        }
                    }

                    composable(
                        "detail/{accountId}",
                        arguments = listOf(navArgument("accountId") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val accountId = backStackEntry.arguments?.getString("accountId")!!
                        val accounts by viewModel.accounts.collectAsState()
                        val account = accounts.find { it.id == accountId }

                        if (account != null) {
                            val categoryName = categories.find { it.id == account.categoryId }?.name ?: "默认分类"
                            AccountDetailScreen(
                                account = account,
                                categoryName = categoryName,
                                onNavigateBack = { navController.popBackStack() },
                                onEdit = { navController.navigate("edit/${account.id}") }
                            )
                        }
                    }

                    composable("categories") {
                        CategoryManageScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }

                    composable("backup") {
                        BackupScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
