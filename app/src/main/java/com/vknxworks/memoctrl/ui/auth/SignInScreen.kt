package com.vknxworks.memoctrl.ui.auth
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.autofill.ContentDataType

import com.vknxworks.memoctrl.ui.theme.pulseBackground
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.foundation.border
import com.vknxworks.memoctrl.ui.components.CtrlSquareButton
import com.vknxworks.memoctrl.ui.components.CtrlSecondaryButton
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vknxworks.memoctrl.ui.components.CtrlTextField
import com.vknxworks.memoctrl.ui.components.CtrlWordmark
import com.vknxworks.memoctrl.ui.components.ctrlSegmentColors
import com.vknxworks.memoctrl.ui.components.ctrlSegmentShape
import com.vknxworks.memoctrl.ui.theme.CtrlColors
import com.vknxworks.memoctrl.ui.theme.CtrlShapes
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.vknxworks.memoctrl.container
import com.vknxworks.memoctrl.data.auth.Credentials
import com.vknxworks.memoctrl.data.auth.HttpFallbackNeeded
import com.vknxworks.memoctrl.data.auth.NewerServerException
import com.vknxworks.memoctrl.data.net.ClientCertificate
import com.vknxworks.memoctrl.ui.components.ConfirmDialog
import com.vknxworks.memoctrl.ui.components.PillButton
import com.vknxworks.memoctrl.ui.components.friendlyMessage
import com.vknxworks.memoctrl.ui.lock.findActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress
import androidx.compose.ui.res.stringResource
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.ui.components.SecureScreen

private const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

/** Whether [address] points at the home network (Android 17 asks the user before apps can reach it). */
private suspend fun isLocalNetwork(address: String): Boolean = withContext(Dispatchers.IO) {
    val raw = address.trim()
    val host = (if (raw.contains("://")) raw else "https://$raw").toHttpUrlOrNull()?.host ?: return@withContext false
    if (host.trimEnd('.').endsWith(".local", ignoreCase = true)) return@withContext true
    runCatching {
        InetAddress.getAllByName(host).any { a ->
            val b = a.address
            !a.isLoopbackAddress && (a.isSiteLocalAddress || a.isLinkLocalAddress || (b.size == 16 && (b[0].toInt() and 0xfe) == 0xfc))
        }
    }.getOrDefault(false)
}

@Composable
fun SignInScreen(onDone: () -> Unit, onCancel: (() -> Unit)?) {
    val context = LocalContext.current
    val c = context.container
    // The password or token is typed (and can be shown) here: never in screenshots, recordings or Recents.
    SecureScreen()
    val scope = rememberCoroutineScope()
    // Signing in again after the saved login was lost: the same server and user, so its memos here go on syncing.
    val again = remember { c.sessions.active.value?.takeIf { it.loginLost }?.account }
    var address by rememberSaveable { mutableStateOf(again?.host.orEmpty()) }
    var label by rememberSaveable { mutableStateOf(again?.label.orEmpty()) }
    // Password sign-in by default; an access token for SSO accounts or if you'd rather make one yourself.
    var usePassword by rememberSaveable { mutableStateOf(true) }
    var username by rememberSaveable { mutableStateOf(again?.username.orEmpty()) }
    // Kept in memory only for this screen; never saved, never written to the phone.
    var password by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var offerHttp by remember { mutableStateOf<String?>(null) }
    var newer by remember { mutableStateOf<NewerServerException?>(null) }
    var certificate by remember { mutableStateOf(ClientCertificate.selectedAlias(context)) }
    var pendingTarget by remember { mutableStateOf<String?>(null) }
    val accounts by c.sessions.accounts.collectAsStateWithLifecycle()
    val hasLocal = accounts.any { it.isLocal }
    val canSubmit = address.isNotBlank() && !busy &&
        (if (usePassword) username.isNotBlank() && password.isNotEmpty() else token.isNotBlank())

    fun attempt(target: String, allowNewer: Boolean = false) {
        busy = true
        error = null
        scope.launch {
            try {
                val credentials = if (usePassword) Credentials.Password(username, password) else Credentials.Token(token)
                c.sessions.signIn(target, credentials, label, allowNewer)
                password = ""
                token = ""
                onDone()
            } catch (e: HttpFallbackNeeded) {
                offerHttp = e.httpUrl
            } catch (e: NewerServerException) {
                pendingTarget = target
                newer = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e.friendlyMessage()
            } finally {
                busy = false
            }
        }
    }

    val localPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val target = pendingTarget
        pendingTarget = null
        if (granted && target != null) attempt(target)
        else if (!granted) error = context.getString(R.string.signin_local_network_denied)
    }

    fun submit() {
        if (!canSubmit) return
        val target = address
        scope.launch {
            val needsPermission = Build.VERSION.SDK_INT >= 37 &&
                ContextCompat.checkSelfPermission(context, ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED &&
                isLocalNetwork(target)
            if (needsPermission) {
                pendingTarget = target
                localPermission.launch(ACCESS_LOCAL_NETWORK)
            } else {
                attempt(target)
            }
        }
    }

    offerHttp?.let { httpUrl ->
        ConfirmDialog(
            stringResource(R.string.signin_http_title),
            stringResource(R.string.signin_http_body),
            stringResource(R.string.signin_http_confirm),
            onDismiss = {
                offerHttp = null
                error = context.getString(R.string.signin_https_failed)
            },
        ) {
            offerHttp = null
            address = httpUrl
            attempt(httpUrl)
        }
    }

    newer?.let { e ->
        ConfirmDialog(
            stringResource(R.string.signin_newer_title),
            e.message ?: stringResource(R.string.signin_newer_body),
            stringResource(R.string.signin_newer_confirm),
            onDismiss = { newer = null; pendingTarget = null },
        ) {
            newer = null
            val target = pendingTarget ?: address
            pendingTarget = null
            attempt(target, allowNewer = true)
        }
    }

    BackHandler(enabled = onCancel != null) { onCancel?.invoke() }

    Box(
        Modifier.fillMaxSize().pulseBackground().systemBarsPadding().imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onCancel != null) {
                    CtrlSquareButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), onClick = onCancel)
                    Spacer(Modifier.width(14.dp))
                }
                CtrlWordmark()
            }
            Text(if (onCancel == null) stringResource(R.string.app_name) else stringResource(if (again != null) R.string.login_lost_title else R.string.signin_add_server), style = MaterialTheme.typography.displaySmall)
            Text(
                stringResource(R.string.signin_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Field(
                address, { address = it },
                label = stringResource(R.string.signin_address),
                placeholder = stringResource(R.string.signin_address_hint),
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                enabled = !busy,
            )
            if (address.trim().startsWith("http://", ignoreCase = true)) {
                Row(
                    Modifier.fillMaxWidth().clip(CtrlShapes.Button).background(CtrlColors.Surface).border(1.dp, CtrlColors.Error.copy(alpha = 0.5f), CtrlShapes.Button).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.LockOpen, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.signin_http_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = usePassword, onClick = { usePassword = true }, shape = ctrlSegmentShape(0, 2), colors = ctrlSegmentColors(), icon = {}, enabled = !busy) {
                    Text(stringResource(R.string.signin_password_tab))
                }
                SegmentedButton(selected = !usePassword, onClick = { usePassword = false }, shape = ctrlSegmentShape(1, 2), colors = ctrlSegmentColors(), icon = {}, enabled = !busy) {
                    Text(stringResource(R.string.signin_token_tab))
                }
            }
            if (usePassword) {
                Field(
                    username, { username = it },
                    label = stringResource(R.string.signin_username),
                    keyboard = KeyboardOptions(imeAction = ImeAction.Next, capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    enabled = !busy,
                )
                Field(
                    password, { password = it },
                    label = stringResource(R.string.signin_password),
                    visual = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                    enabled = !busy,
                    trailing = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (showToken) R.string.signin_hide_password else R.string.signin_show_password))
                        }
                    },
                )
                Text(
                    stringResource(R.string.signin_password_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Field(
                    token, { token = it },
                    label = stringResource(R.string.signin_token),
                    // An access token, not a login: other apps' autofill services shouldn't offer to save it.
                    modifier = Modifier.semantics { contentDataType = ContentDataType.None },
                    visual = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                    enabled = !busy,
                    trailing = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (showToken) R.string.signin_hide_token else R.string.signin_show_token))
                        }
                    },
                )
                Text(
                    stringResource(R.string.signin_token_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Field(
                label, { label = it },
                label = stringResource(R.string.signin_account_name),
                placeholder = stringResource(R.string.signin_account_name_hint),
                keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                actions = KeyboardActions(onDone = { submit() }),
                enabled = !busy,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CtrlShapes.Button)
                    .background(CtrlColors.Surface)
                    .border(1.dp, CtrlColors.ControlOutline, CtrlShapes.Button)
                    .clickable(enabled = !busy) {
                        val activity = context.findActivity() ?: return@clickable
                        ClientCertificate.choose(activity) { ok -> if (ok) certificate = ClientCertificate.selectedAlias(context) }
                    }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Badge, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.client_certificate), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        certificate?.let { stringResource(R.string.signin_certificate_using, it) } ?: stringResource(R.string.signin_certificate_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            if (busy) {
                Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = CtrlColors.AccentText) }
            } else {
                PillButton(stringResource(R.string.signin_button), onClick = ::submit, enabled = canSubmit, modifier = Modifier.fillMaxWidth())
            }
            Text(
                stringResource(R.string.signin_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // No server (yet): memos stay on the phone. Only offered when there isn't a local-only account already.
            if (!hasLocal) {
                CtrlSecondaryButton(
                    stringResource(R.string.local_use_without_server),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                c.sessions.useWithoutServer()
                                onDone()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                error = e.friendlyMessage()
                            } finally {
                                busy = false
                            }
                        }
                    },
                    icon = Icons.Outlined.PhoneAndroid,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.local_use_without_server_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    enabled: Boolean = true,
    visual: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    CtrlTextField(
        value = value,
        onValueChange = onChange,
        label = label,
        placeholder = placeholder,
        singleLine = true,
        enabled = enabled,
        keyboardOptions = keyboard,
        keyboardActions = actions,
        visualTransformation = visual,
        trailingIcon = trailing,
        modifier = modifier,
    )
}
