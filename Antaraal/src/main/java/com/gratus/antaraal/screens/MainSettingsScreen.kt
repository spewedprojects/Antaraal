package com.gratus.antaraal.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.gratus.antaraal.R
import com.gratus.antaraal.AboutActivity
import com.gratus.antaraal.util.append
import com.gratus.antaraal.util.prefs
import com.gratus.usagepeek.DatabaseExporter
import androidx.compose.ui.graphics.vector.ImageVector

data class SettingsMenuActionItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit
)

@Composable
fun MainSettingsContent(
    contentPadding: PaddingValues = PaddingValues(),
    onNavigate: (SettingsScreenRoute) -> Unit,
    onNavigateToRoutines: () -> Unit,
    onNavigateToWebsiteBlocklist: () -> Unit
) {
    val context = LocalContext.current
    var enableOverlay by remember { mutableStateOf(prefs.getBoolean("enable_overlay", false)) }

    val isPerAppLanguageSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val topGroupSize = if (isPerAppLanguageSupported) 2 else 1

    val menuItems = listOf(
        SettingsMenuActionItem(
            icon = Icons.Rounded.Event,
            title = "Routines",
            subtitle = "Schedule automations",
            onClick = onNavigateToRoutines
        ),
        SettingsMenuActionItem(
            icon = Icons.Rounded.Block,
            title = "Website Blocklist",
            subtitle = "Block distracting sites",
            onClick = onNavigateToWebsiteBlocklist
        ),
        SettingsMenuActionItem(
            icon = Icons.Rounded.HourglassEmpty,
            title = stringResource(R.string.mindful_launch_settings),
            subtitle = stringResource(R.string.mindful_launch_subtitle),
            onClick = { onNavigate(SettingsScreenRoute.MindfulLaunch) }
        ),
        SettingsMenuActionItem(
            icon = Icons.Rounded.Notifications,
            title = stringResource(R.string.notifications),
            subtitle = stringResource(R.string.notifications_subtitle),
            onClick = { onNavigate(SettingsScreenRoute.Notifications) }
        ),
        SettingsMenuActionItem(
            icon = Icons.Rounded.Save,
            title = "Export Usage DB",
            subtitle = "Save app usage statistics",
            onClick = { DatabaseExporter.exportDatabase(context) }
        ),
        SettingsMenuActionItem(
            icon = Icons.Rounded.Info,
            title = stringResource(R.string.about),
            subtitle = stringResource(R.string.about_subtitle),
            onClick = {
                context.startActivity(Intent(context, AboutActivity::class.java))
            }
        )
    )

    fun toggleOverlay(newValue: Boolean) {
        if (newValue && !Settings.canDrawOverlays(context)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
        } else {
            enableOverlay = newValue
            prefs.edit { putBoolean("enable_overlay", newValue) }
            val serviceIntent = Intent(context, com.gratus.usagepeek.OverlayService::class.java)
            if (newValue) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } else {
                context.stopService(serviceIntent)
            }
        }
    }

    LazyColumn(
        contentPadding = contentPadding.append(horizontal = 16.dp)
    ) {
        item {
            SettingsCard(index = 0, listSize = topGroupSize) {
                ListItem(
                    modifier = Modifier
                        .clickable { toggleOverlay(!enableOverlay) }
                        .padding(4.dp),
                    headlineContent = {
                        Text(
                            text = "Screen Time Overlay",
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    supportingContent = {
                        Text(
                            text = "Displays a harmless bubble showing your daily usage on selected apps. It runs entirely on your device and does not send any data externally.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = enableOverlay,
                            onCheckedChange = { toggleOverlay(it) }
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }

        if (isPerAppLanguageSupported) {
            item {
                SettingsCard(index = 1, listSize = topGroupSize) {
                    ListItem(
                        modifier = Modifier
                            .clickable {
                                val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                context.startActivity(intent)
                            }
                            .padding(4.dp),
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        },
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.app_language),
                                style = MaterialTheme.typography.titleMedium
                            )
                        },
                        supportingContent = {
                            Text(
                                text = stringResource(R.string.app_language_description),
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }

        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp))
        }

        itemsIndexed(
            items = menuItems,
            key = { _, item -> item.title }
        ) { index, item ->
            // Use custom row since SettingsMenuItemRow might expect SettingsMenuItem
            SettingsCard(index = index, listSize = menuItems.size) {
                ListItem(
                    modifier = Modifier
                        .clickable { item.onClick() }
                        .padding(4.dp),
                    leadingContent = {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    },
                    headlineContent = {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    supportingContent = {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        }

//        item {
//            Spacer(modifier = Modifier.height(16.dp))
//            DonateButton()
//        }
    }
}

@Composable
fun SettingsCard(
    index: Int,
    listSize: Int,
    content: @Composable () -> Unit
) {
    val shape = when {
        listSize == 1 -> RoundedCornerShape(24.dp)
        index == 0 -> RoundedCornerShape(
            topStart = 24.dp,
            topEnd = 24.dp,
            bottomStart = 6.dp,
            bottomEnd = 6.dp
        )

        index == listSize - 1 -> RoundedCornerShape(
            topStart = 6.dp,
            topEnd = 6.dp,
            bottomStart = 24.dp,
            bottomEnd = 24.dp
        )

        else -> RoundedCornerShape(6.dp)
    }

    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + scaleIn(
            initialScale = 0.95f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
        ),
        exit = fadeOut() + shrinkVertically()
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = shape
        ) {
            content()
        }
    }
}

@Preview(name = "Main Settings Screen", showSystemUi = true)
@Composable
fun MainSettingsScreenPreview() {
    com.gratus.antaraal.previews.PreviewWrapper(darkTheme = false) {
        MainSettingsContent(
            contentPadding = PaddingValues(0.dp),
            onNavigate = {},
            onNavigateToRoutines = {},
            onNavigateToWebsiteBlocklist = {}
        )
    }
}

