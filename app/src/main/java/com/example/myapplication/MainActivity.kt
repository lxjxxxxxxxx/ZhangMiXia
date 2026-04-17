package com.example.myapplication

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
import com.example.myapplication.data.AccountRepository
import com.example.myapplication.ui.screens.AccountDetailScreen
import com.example.myapplication.ui.screens.AccountEditScreen
import com.example.myapplication.ui.screens.AccountListScreen
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.example.myapplication.viewmodel.PasswordManagerViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val accountRepository = AccountRepository(this)

        setContent {
            MyApplicationTheme {
                val navController = rememberNavController()
                val viewModel: PasswordManagerViewModel = viewModel(
                    factory = PasswordManagerViewModel.Factory(accountRepository)
                )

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
                            }
                        )
                    }

                    composable("edit") {
                        AccountEditScreen(
                            account = null,
                            onNavigateBack = { navController.popBackStack() },
                            onSave = { account ->
                                viewModel.addAccount(account)
                                navController.popBackStack()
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
                                onNavigateBack = { navController.popBackStack() },
                                onSave = { updatedAccount ->
                                    viewModel.updateAccount(updatedAccount)
                                    navController.popBackStack()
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
                            AccountDetailScreen(
                                account = account,
                                onNavigateBack = { navController.popBackStack() },
                                onEdit = { navController.navigate("edit/${account.id}") }
                            )
                        }
                    }
                }
            }
        }
    }
}
