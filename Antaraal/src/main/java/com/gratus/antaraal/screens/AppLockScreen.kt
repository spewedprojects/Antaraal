package com.gratus.antaraal.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gratus.antaraal.R
import com.gratus.antaraal.util.AndroidUtilities
import com.gratus.antaraal.util.AppLockManager
import kotlinx.coroutines.delay
import kotlin.math.ceil

private object DisabledPasteTextToolbar : TextToolbar {
    override val status: TextToolbarStatus = TextToolbarStatus.Hidden
    override fun hide() {}
    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        // Intentionally no-op to block clipboard paste during high-friction unlock
    }
}

@Composable
fun AppLockGateScreen(
    actionDescription: String,
    onCancel: () -> Unit,
    onUnlocked: () -> Unit
) {
    BackHandler(onBack = onCancel)

    val context = LocalContext.current
    val lockType = remember { AppLockManager.getLockType() }
    val isPin = lockType == AppLockManager.LockType.PIN
    val codeLabel = if (isPin) "PIN" else "Passcode"

    var completedEntries by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var cooldownEndElapsedMs by remember { mutableLongStateOf(0L) }
    var cooldownSecondsLeft by remember { mutableIntStateOf(0) }

    LaunchedEffect(cooldownEndElapsedMs) {
        if (cooldownEndElapsedMs <= 0L) {
            cooldownSecondsLeft = 0
            return@LaunchedEffect
        }
        while (true) {
            val remainingMs = cooldownEndElapsedMs - SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) {
                cooldownSecondsLeft = 0
                cooldownEndElapsedMs = 0L
                break
            }
            cooldownSecondsLeft = ceil(remainingMs / 1000.0).toInt()
            delay(200L)
        }
    }

    val isCoolingDown = cooldownSecondsLeft > 0

    val submitEntry = {
        if (!isCoolingDown && input.isNotEmpty()) {
            val valid = AppLockManager.verifyPasscode(input)
            input = ""
            if (valid) {
                errorMessage = null
                val nextCount = completedEntries + 1
                if (nextCount >= AppLockManager.REQUIRED_UNLOCK_COUNT) {
                    AndroidUtilities.vibrate(context, 120)
                    onUnlocked()
                } else {
                    completedEntries = nextCount
                    AndroidUtilities.vibrate(context, 60)
                    cooldownEndElapsedMs =
                        SystemClock.elapsedRealtime() + AppLockManager.COOLDOWN_SECONDS * 1000L
                    cooldownSecondsLeft = AppLockManager.COOLDOWN_SECONDS
                }
            } else {
                errorMessage = "Incorrect $codeLabel. Wait ${AppLockManager.COOLDOWN_SECONDS}s before retrying."
                AndroidUtilities.vibrate(context, 250)
                cooldownEndElapsedMs =
                    SystemClock.elapsedRealtime() + AppLockManager.COOLDOWN_SECONDS * 1000L
                cooldownSecondsLeft = AppLockManager.COOLDOWN_SECONDS
            }
        }
    }

    val progress by animateFloatAsState(
        targetValue = completedEntries.toFloat() / AppLockManager.REQUIRED_UNLOCK_COUNT.toFloat(),
        label = "unlock_progress"
    )

    CompositionLocalProvider(LocalTextToolbar provides DisabledPasteTextToolbar) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    modifier = Modifier.size(72.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "App Lock",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Enter your $codeLabel ${AppLockManager.REQUIRED_UNLOCK_COUNT} times (${AppLockManager.COOLDOWN_SECONDS}s interval) to $actionDescription.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Entry ${completedEntries + 1} of ${AppLockManager.REQUIRED_UNLOCK_COUNT}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "$completedEntries / ${AppLockManager.REQUIRED_UNLOCK_COUNT} verified",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        if (isCoolingDown) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp, horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Timer,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Next entry available in ${cooldownSecondsLeft}s",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { next ->
                                    // Reject multi-character paste bursts from IME clipboard strips
                                    if (next.length - input.length > 1) return@OutlinedTextField
                                    if (isPin && !next.all { it.isDigit() }) return@OutlinedTextField
                                    input = next
                                    if (errorMessage != null) errorMessage = null
                                },
                                label = { Text("Enter $codeLabel") },
                                singleLine = true,
                                visualTransformation = if (passwordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { submitEntry() }
                                ),
                                trailingIcon = {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (passwordVisible) "Hide" else "Show"
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp)
                            )
                        }

                        if (errorMessage != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = { submitEntry() },
                            enabled = !isCoolingDown && input.length >= AppLockManager.MIN_PASSCODE_LENGTH,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = if (isCoolingDown) {
                                    "Wait ${cooldownSecondsLeft}s"
                                } else if (completedEntries + 1 == AppLockManager.REQUIRED_UNLOCK_COUNT) {
                                    "Verify Final Entry & Continue"
                                } else {
                                    "Verify Entry (${completedEntries + 1}/${AppLockManager.REQUIRED_UNLOCK_COUNT})"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        TextButton(onClick = onCancel) {
                            Text(text = stringResource(R.string.cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppLockSetupDialog(
    initialType: AppLockManager.LockType = AppLockManager.getLockType(),
    onDismiss: () -> Unit,
    onPasscodeSaved: () -> Unit
) {
    var selectedType by remember { mutableStateOf(initialType) }
    var firstEntry by remember { mutableStateOf("") }
    var confirmEntry by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val isPin = selectedType == AppLockManager.LockType.PIN
    val label = if (isPin) "PIN" else "Passcode"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Configure App Lock",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Requires 10 entries (20s apart) to deactivate Mindful Launch, remove selected apps, or open Mindful Launch settings while active. Opening the app stays zero friction.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedType == AppLockManager.LockType.PIN,
                        onClick = {
                            selectedType = AppLockManager.LockType.PIN
                            firstEntry = ""
                            confirmEntry = ""
                            errorText = null
                        },
                        label = { Text("Numeric PIN") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = selectedType == AppLockManager.LockType.ALPHANUMERIC,
                        onClick = {
                            selectedType = AppLockManager.LockType.ALPHANUMERIC
                            firstEntry = ""
                            confirmEntry = ""
                            errorText = null
                        },
                        label = { Text("Alphanumeric") },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = firstEntry,
                    onValueChange = { next ->
                        if (isPin && !next.all { it.isDigit() }) return@OutlinedTextField
                        firstEntry = next
                        errorText = null
                    },
                    label = { Text("New $label (min ${AppLockManager.MIN_PASSCODE_LENGTH} chars)") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password,
                        imeAction = ImeAction.Next
                    ),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    value = confirmEntry,
                    onValueChange = { next ->
                        if (isPin && !next.all { it.isDigit() }) return@OutlinedTextField
                        confirmEntry = next
                        errorText = null
                    },
                    label = { Text("Confirm $label") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        firstEntry.length < AppLockManager.MIN_PASSCODE_LENGTH -> {
                            errorText = "$label must be at least ${AppLockManager.MIN_PASSCODE_LENGTH} characters."
                        }
                        firstEntry != confirmEntry -> {
                            errorText = "${label}s do not match."
                        }
                        else -> {
                            AppLockManager.setPasscode(firstEntry, selectedType)
                            onPasscodeSaved()
                        }
                    }
                }
            ) {
                Text("Save & Enable")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun SinglePasscodeVerifyDialog(
    title: String,
    onDismiss: () -> Unit,
    onVerified: () -> Unit
) {
    val lockType = remember { AppLockManager.getLockType() }
    val isPin = lockType == AppLockManager.LockType.PIN
    val label = if (isPin) "PIN" else "Passcode"
    var input by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter your current $label to continue.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { next ->
                        if (isPin && !next.all { it.isDigit() }) return@OutlinedTextField
                        input = next
                        errorText = null
                    },
                    label = { Text("Current $label") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (AppLockManager.verifyPasscode(input)) {
                        onVerified()
                    } else {
                        input = ""
                        errorText = "Incorrect $label."
                    }
                }
            ) {
                Text("Confirm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
