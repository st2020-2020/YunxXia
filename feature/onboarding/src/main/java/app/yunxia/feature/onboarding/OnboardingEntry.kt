package app.yunxia.feature.onboarding

import androidx.compose.runtime.Composable
import app.yunxia.core.data.CredentialType

/** First launch: what the app does and why a RAM sub-account key is recommended. */
@Composable
fun WelcomeScreen(
    onAddAccount: (CredentialType) -> Unit,
    onUpdate: () -> Unit,
    updateHint: String?,
) {
    WelcomeContent(onAddAccount, onUpdate, updateHint)
}

/**
 * Add a new account, or edit one when [editAccountId] is set.
 * Calls [onSaved] after the account is stored and made current.
 */
@Composable
fun AddAccountScreen(
    initialType: CredentialType,
    editAccountId: String?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    AddAccountRoute(initialType, editAccountId, onBack, onSaved)
}
