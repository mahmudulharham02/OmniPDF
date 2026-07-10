package com.example

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolScreenController
import com.example.ui.screens.PdfDisplayPageContent
import com.example.ui.theme.MyApplicationTheme
import com.example.util.PDFManager
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val isDark by viewModel.isPitchDark.collectAsState()
            val useMonospace by viewModel.useMonospace.collectAsState()
            val selectedFile by viewModel.selectedFile.collectAsState()

            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current

            // Disposable Lifecycle Observer to refresh permission status instantly on resume
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.updatePermissionStatus()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            MyApplicationTheme(
                isPitchDark = isDark,
                useMonospace = useMonospace
            ) {
                val navController = rememberNavController()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                var lastBackPressTime by remember { mutableLongStateOf(0L) }
                val snackbarHostState = remember { SnackbarHostState() }
                val coroutineScope = rememberCoroutineScope()

                // Double back to quit ONLY from the dashboard
                BackHandler(enabled = currentRoute == "dashboard") {
                    val currentTime = System.currentTimeMillis()
                    if (currentTime - lastBackPressTime < 2000) {
                        finishAffinity()
                    } else {
                        lastBackPressTime = currentTime
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar(
                                message = "Press back again to quit OmniPDF",
                                duration = SnackbarDuration.Short
                            )
                        }
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        // Password Challenge state for AES-256 protected files
                        var showPasswordDialog by remember { mutableStateOf(false) }
                        var pendingEncryptedFile by remember { mutableStateOf<File?>(null) }
                        var challengePassword by remember { mutableStateOf("") }

                        // Monitor file changes to prompt for password if encrypted
                        LaunchedEffect(selectedFile) {
                            if (selectedFile != null && PDFManager.isOmniPdfEncrypted(selectedFile!!)) {
                                pendingEncryptedFile = selectedFile
                                showPasswordDialog = true
                            }
                        }

                        // Secure File Locker Password Dialog
                        if (showPasswordDialog && pendingEncryptedFile != null) {
                            AlertDialog(
                                onDismissRequest = {
                                    showPasswordDialog = false
                                    pendingEncryptedFile = null
                                    challengePassword = ""
                                },
                                title = {
                                    Text(
                                        text = "🔒 Secure Vault Password",
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                text = {
                                    Column {
                                        Text(
                                            text = "This PDF file is protected inside the OmniPDF AES secure vault. Enter the password key to decrypt and view standard document assets.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(bottom = 12.dp)
                                        )
                                        OutlinedTextField(
                                            value = challengePassword,
                                            onValueChange = { challengePassword = it },
                                            label = { Text("Locker Password") },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("vault_password_input")
                                        )
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            viewModel.attemptDecryptAndOpen(
                                                pendingEncryptedFile!!,
                                                challengePassword,
                                                onSuccess = {
                                                    showPasswordDialog = false
                                                    pendingEncryptedFile = null
                                                    challengePassword = ""
                                                    Toast.makeText(context, "Decrypted successfully!", Toast.LENGTH_SHORT).show()
                                                },
                                                onFailure = {
                                                    Toast.makeText(context, "Invalid password key. Decryption failed.", Toast.LENGTH_LONG).show()
                                                }
                                            )
                                        },
                                        modifier = Modifier.testTag("vault_confirm_button")
                                    ) {
                                        Text("Decrypt")
                                    }
                                },
                                dismissButton = {
                                    TextButton(
                                        onClick = {
                                            showPasswordDialog = false
                                            pendingEncryptedFile = null
                                            challengePassword = ""
                                        }
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            )
                        }

                        NavHost(
                            navController = navController,
                            startDestination = "splash"
                        ) {
                            composable("splash") {
                                SplashScreen(
                                    onTimeout = {
                                        navController.navigate("dashboard") {
                                            popUpTo("splash") { inclusive = true }
                                        }
                                    }
                                )
                            }
                            composable("dashboard") {
                                DashboardScreen(
                                    viewModel = viewModel,
                                    onNavigateToTool = { toolId ->
                                        navController.navigate("tool/$toolId") {
                                            launchSingleTop = true
                                        }
                                    },
                                    onNavigateToSettings = {
                                        navController.navigate("settings") {
                                            launchSingleTop = true
                                        }
                                    }
                                )
                            }
                            composable("settings") {
                                SettingsScreen(
                                    viewModel = viewModel,
                                    onBack = {
                                        navController.popBackStack()
                                    }
                                )
                            }
                            composable("tool/{toolId}") { backStackEntry ->
                                val toolId = backStackEntry.arguments?.getString("toolId") ?: "viewer"
                                ToolScreenController(
                                    toolId = toolId,
                                    viewModel = viewModel,
                                    onBack = {
                                        navController.popBackStack()
                                    },
                                    onOpenFile = { file ->
                                        viewModel.selectFile(file)
                                        navController.navigate("pdf_display?filePath=${Uri.encode(file.absolutePath)}") {
                                            launchSingleTop = true
                                        }
                                    }
                                )
                            }
                            composable(
                                route = "pdf_display?filePath={filePath}",
                                arguments = listOf(
                                    navArgument("filePath") {
                                        type = NavType.StringType
                                        nullable = true
                                    }
                                )
                            ) { backStackEntry ->
                                val filePath = backStackEntry.arguments?.getString("filePath")?.let { Uri.decode(it) }
                                if (filePath != null) {
                                    val file = File(filePath)
                                    // Set file in viewmodel
                                    if (viewModel.selectedFile.value?.absolutePath != filePath) {
                                        viewModel.selectFile(file)
                                    }
                                    PdfDisplayPageContent(
                                        viewModel = viewModel,
                                        file = file,
                                        onBack = {
                                            viewModel.clearSelectedFile()
                                            navController.popBackStack()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SplashScreen(onTimeout: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1500)
        onTimeout()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(100.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PictureAsPdf,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "OmniPDF",
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "On-Device PDF Utilities",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
            )
        }
    }
}
