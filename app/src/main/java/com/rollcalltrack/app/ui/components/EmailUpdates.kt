package com.rollcalltrack.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rollcalltrack.app.R
import com.rollcalltrack.app.ui.theme.Civic
import com.rollcalltrack.app.ui.theme.HeaderTitle
import com.rollcalltrack.app.ui.theme.SerifTitle
import com.rollcalltrack.app.updates.NEWSLETTER_COPY
import com.rollcalltrack.app.updates.SKIP_FOR_NOW

@Composable
fun OnboardingEmailPrompt(
    email: String,
    newsletter: Boolean,
    submitting: Boolean,
    error: String?,
    onEmail: (String) -> Unit,
    onNewsletter: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onSkip: () -> Unit,
) {
    val sink = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxSize()
            .background(Civic.Stone)
            .clickable(interactionSource = sink, indication = null, onClick = {}),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Civic.Navy)
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Text("RollCallTrack", style = HeaderTitle)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            Text(
                "APP UPDATES",
                color = Civic.Faint,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.15.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Hear when a new version is ready",
                style = SerifTitle.copy(fontSize = 28.sp, lineHeight = 34.sp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "RollCallTrack is installed directly, so this is how we tell you a new version is out. Add an email for those alerts.",
                color = Civic.Muted,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
            Spacer(Modifier.height(22.dp))
            UpdateEmailField(
                value = email,
                onValueChange = { if (!submitting) onEmail(it) },
                onSubmit = { if (!submitting) onSubmit() },
                contentDescription = "Email for app update alerts",
            )
            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(error, color = Civic.Crimson, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(8.dp))
            NewsletterCheck(checked = newsletter, enabled = !submitting, onChange = onNewsletter)
            Spacer(Modifier.height(18.dp))
            PrimaryEmailButton(
                label = if (submitting) "Saving…" else "Email me update alerts",
                enabled = !submitting,
                onClick = onSubmit,
            )
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = SKIP_FOR_NOW }
                    .clickable(role = Role.Button, onClick = onSkip)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(SKIP_FOR_NOW, color = Civic.Navy, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun EmailUpdatesCard(
    email: String,
    newsletter: Boolean,
    subscribedEmail: String,
    submitting: Boolean,
    error: String?,
    notice: String?,
    onEmail: (String) -> Unit,
    onNewsletter: (Boolean) -> Unit,
    onSave: () -> Unit,
) {
    Column(Modifier.padding(bottom = 10.dp).civicCard().padding(16.dp)) {
        Text("Email updates & newsletter", style = SerifTitle)
        Spacer(Modifier.height(6.dp))
        Text(
            if (subscribedEmail.isBlank()) {
                "Get a short note when a new version is ready. The weekly newsletter stays off unless you check it."
            } else {
                "Update alerts go to $subscribedEmail."
            },
            color = Civic.Muted,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(12.dp))
        UpdateEmailField(
            value = email,
            onValueChange = { if (!submitting) onEmail(it) },
            onSubmit = { if (!submitting) onSave() },
            contentDescription = "Email for app update alerts",
        )
        NewsletterCheck(checked = newsletter, enabled = !submitting, onChange = onNewsletter)
        if (!error.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(error, color = Civic.Crimson, fontSize = 13.sp, lineHeight = 18.sp)
        } else if (!notice.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(notice, color = Civic.ConfirmedFg, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        PrimaryEmailButton(
            label = when {
                submitting -> "Saving…"
                subscribedEmail.isBlank() -> "Email me updates"
                else -> "Save"
            },
            enabled = !submitting,
            onClick = onSave,
        )
    }
}

@Composable
fun UpdateAvailableBanner(label: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFFFFF8E8))
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = Civic.Navy,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 18.sp,
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(vertical = 10.dp),
        )
        Box(
            Modifier
                .size(40.dp)
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = "Dismiss update",
                tint = Civic.Navy,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun NewsletterCheck(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = NEWSLETTER_COPY },
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = { if (enabled) onChange(it) },
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = Civic.Navy,
                uncheckedColor = Civic.Muted,
                checkmarkColor = Color.White,
            ),
        )
        Text(
            NEWSLETTER_COPY,
            color = Civic.Navy,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier
                .weight(1f)
                .padding(top = 12.dp, end = 4.dp)
                .clickable(enabled = enabled, role = Role.Checkbox) { onChange(!checked) },
        )
    }
}

@Composable
private fun UpdateEmailField(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    contentDescription: String,
) {
    BasicTextField(
        value = value,
        onValueChange = { onValueChange(it.take(200)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        textStyle = TextStyle(color = Civic.Navy, fontSize = 16.sp),
        cursorBrush = SolidColor(Civic.Navy),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.contentDescription = contentDescription }
            .background(Color.White, RoundedCornerShape(12.dp))
            .border(1.dp, Civic.Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 14.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) {
                    Text("Email address", color = Civic.Faint, fontSize = 16.sp)
                }
                inner()
            }
        },
    )
}

@Composable
private fun PrimaryEmailButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(if (enabled) Civic.Navy else Civic.Navy.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
        )
    }
}
