/*
 *     Copyright (C) 2022 - 2026 Mateus Rodrigues Costa
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Affero General Public License as
 *     published by the Free Software Foundation, either version 3 of the
 *     License, or (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Affero General Public License for more details.
 *
 *     You should have received a copy of the GNU Affero General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.mateusrodcosta.apps.share2storage

import android.Manifest
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.AnticipateInterpolator
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.core.animation.doOnEnd
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mateusrodcosta.apps.share2storage.core.ui.theme.SaveLocallyTheme
import com.mateusrodcosta.apps.share2storage.features.about.AboutScreen
import com.mateusrodcosta.apps.share2storage.features.main.MainScreen
import com.mateusrodcosta.apps.share2storage.features.settings.SettingsScreen
import com.mateusrodcosta.apps.share2storage.features.settings.SettingsViewModel
import com.mateusrodcosta.apps.share2storage.navigation.Routes
import org.koin.androidx.viewmodel.ext.android.viewModel
import com.mateusrodcosta.apps.share2storage.core.resources.R as RResources

class MainActivity : ComponentActivity() {

    private val settingsViewModel: SettingsViewModel by viewModel()
    private var openPreferencesFromNewIntent by mutableStateOf(false)

    private val requestNotificationPermissionLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                Toast.makeText(this, RResources.string.message_notification_permission_granted, Toast.LENGTH_SHORT).show()
            } else {
                val messageRes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                ) {
                    RResources.string.message_notification_permission_denied
                } else {
                    RResources.string.message_notification_permission_check_denied
                }
                Toast.makeText(this, messageRes, Toast.LENGTH_LONG).show()
            }
        }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    Toast.makeText(
                        this,
                        RResources.string.message_notification_permission_check_denied,
                        Toast.LENGTH_LONG,
                    ).show()
                }
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                Toast.makeText(
                    this,
                    RResources.string.message_notification_permission_check_denied,
                    Toast.LENGTH_LONG,
                ).show()
            }
        } else if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            Toast.makeText(
                this,
                RResources.string.message_notification_permission_check_denied,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            checkNotificationPermission()
        }

        splashScreen.setKeepOnScreenCondition {
            !settingsViewModel.isReady.value
        }

        splashScreen.setOnExitAnimationListener { splashScreenViewProvider ->
            val fadeOut = ObjectAnimator.ofFloat(
                splashScreenViewProvider.view,
                View.ALPHA,
                1f,
                0f
            )

            fadeOut.duration = 400L
            fadeOut.interpolator = AnticipateInterpolator()

            fadeOut.doOnEnd {
                splashScreenViewProvider.remove()
            }

            fadeOut.start()
        }

        setContent {
            val isReady by settingsViewModel.isReady.collectAsState()
            ReportDrawnWhen { isReady }

            if (isReady) {
                val isDarkTheme = isSystemInDarkTheme()

                val barStyle = if (isDarkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }

                LaunchedEffect(isDarkTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = barStyle,
                        navigationBarStyle = barStyle
                    )
                }

                SaveLocallyTheme(darkTheme = isDarkTheme) {
                    val navController = rememberNavController()
                    val isFromAppInfo = intent.action == Intent.ACTION_APPLICATION_PREFERENCES
                    val startDestination = if (isFromAppInfo) Routes.Settings else Routes.Main

                    LaunchedEffect(openPreferencesFromNewIntent) {
                        if (openPreferencesFromNewIntent) {
                            openPreferencesFromNewIntent = false
                            navController.navigate(Routes.Settings) {
                                launchSingleTop = true
                            }
                        }
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        NavHost(
                            navController = navController,
                            startDestination = startDestination
                        ) {
                            composable<Routes.Main> {
                                MainScreen(
                                    openSettings = {
                                        navController.navigate(Routes.Settings)
                                    },
                                    headerIcon = painterResource(R.drawable.ic_launcher_foreground)
                                )
                            }

                            composable<Routes.Settings> {
                                SettingsScreen(
                                    settingsViewModel = settingsViewModel,
                                    onNavigateToAbout = {
                                        navController.navigate(Routes.About)
                                    },
                                    onBackClick = {
                                        if (isFromAppInfo) finish() else navController.popBackStack()
                                    }
                                )
                            }

                            composable<Routes.About> {
                                AboutScreen(
                                    onBackClick = {
                                        navController.popBackStack()
                                    },
                                    versionName = BuildConfig.VERSION_NAME,
                                    appIcon = painterResource(R.drawable.ic_launcher_monochrome)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_APPLICATION_PREFERENCES) {
            openPreferencesFromNewIntent = true
        }
    }
}
