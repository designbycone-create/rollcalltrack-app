package com.rollcalltrack.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.rollcalltrack.app.billing.Plan
import com.rollcalltrack.app.billing.checkoutButtonLabel
import com.rollcalltrack.app.billing.renewalLine
import com.rollcalltrack.app.ui.theme.Civic
import com.rollcalltrack.app.ui.theme.SerifTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpgradeSheet(
    visible: Boolean,
    plan: Plan,
    restoreEmail: String,
    restoring: Boolean,
    note: String?,
    reason: String?,
    onSelect: (Plan) -> Unit,
    onRestoreEmail: (String) -> Unit,
    onCheckout: (Plan) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
    onTerms: () -> Unit,
    onPrivacy: () -> Unit,
) {
    if (!visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
        scrimColor = Civic.Navy.copy(alpha = 0.46f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFFD9D4CA)) },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Civic.Navy),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_capitol),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(Modifier.size(14.dp))
                Column {
                    Text("Roll Call Track Pro", color = Civic.Navy, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text("Watchlist, alerts, saved bills, and export", color = Civic.Muted, fontSize = 14.sp)
                }
            }
            if (!reason.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(reason, color = Civic.Navy, fontSize = 13.5.sp)
            }
            Spacer(Modifier.height(16.dp))
            PlanCard(Plan.Monthly, plan == Plan.Monthly) { onSelect(Plan.Monthly) }
            Spacer(Modifier.height(10.dp))
            PlanCard(Plan.Yearly, plan == Plan.Yearly) { onSelect(Plan.Yearly) }
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, Civic.Line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CheckLine("Personal Lawmaker Watchlist")
                CheckLine("Real-Time Background Notifications for Watchlist Votes & STOCK Act Trades")
                CheckLine("Saved Bill Tracking & Status Alerts")
                CheckLine("One-Tap CSV & PDF Export of Trades & Votes")
                CheckLine("Advanced STOCK Act Trade Filters & Faster Refresh")
                CheckLine("100% Ad-Free, Nonpartisan Congressional Record")
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pay with", color = Civic.Muted, fontSize = 13.sp)
                Spacer(Modifier.size(8.dp))
                PayChip("Card")
                Spacer(Modifier.size(6.dp))
                PayChip("Google Pay")
                Spacer(Modifier.size(6.dp))
                PayChip("Link")
            }
            Spacer(Modifier.height(12.dp))
            CheckoutButton(checkoutButtonLabel(Plan.Monthly), filled = plan == Plan.Monthly) {
                onCheckout(Plan.Monthly)
            }
            Spacer(Modifier.height(8.dp))
            CheckoutButton(checkoutButtonLabel(Plan.Yearly), filled = plan == Plan.Yearly) {
                onCheckout(Plan.Yearly)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Restore with this device, or the email on your Stripe receipt.",
                color = Civic.Muted,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(8.dp))
            ReceiptEmailField(restoreEmail, onRestoreEmail)
            Spacer(Modifier.height(4.dp))
            Text(
                if (restoring) "Checking purchase…" else "Restore purchase",
                color = Civic.Navy,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, enabled = !restoring, onClick = onRestore)
                    .padding(vertical = 10.dp),
            )
            if (!note.isNullOrBlank()) {
                Text(note, color = Civic.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Secure checkout by Stripe opens in your browser.",
                    color = Civic.Faint,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
                Row {
                    Text(renewalLine(plan), color = Civic.Faint, fontSize = 12.sp)
                    Text(" · ", color = Civic.Faint, fontSize = 12.sp)
                    Text(
                        "Terms",
                        color = Civic.Navy,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onTerms),
                    )
                    Text(" · ", color = Civic.Faint, fontSize = 12.sp)
                    Text(
                        "Privacy",
                        color = Civic.Navy,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable(role = Role.Button, onClick = onPrivacy),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanCard(plan: Plan, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) Civic.Navy else Civic.Line, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(plan.eyebrow, color = Civic.Faint, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(plan.price, color = Civic.Navy, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(
                    "  ${plan.period}",
                    color = Civic.Muted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            if (plan.save != null) {
                Text(plan.save, color = Civic.ConfirmedFg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (selected) Civic.Navy else Color.Transparent)
                .border(1.5.dp, if (selected) Civic.Navy else Civic.Line, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Text("✓", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CheckLine(text: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = Civic.Crimson,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text,
            color = Civic.Navy,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
            style = SerifTitle.copy(fontSize = 14.sp, lineHeight = 18.sp),
        )
    }
}

@Composable
private fun CheckoutButton(label: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (filled) Civic.Navy else Color.White)
            .border(1.5.dp, Civic.Navy, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (filled) Color.White else Civic.Navy,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun ReceiptEmailField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    BasicTextField(
        value = value,
        onValueChange = { onValueChange(it.take(200)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Done,
        ),
        textStyle = TextStyle(color = Civic.Navy, fontSize = 15.sp),
        cursorBrush = SolidColor(Civic.Navy),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Email used at Stripe checkout" }
            .background(Civic.PayPill, RoundedCornerShape(12.dp))
            .border(1.dp, Civic.Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) {
                    Text("Email used at Stripe checkout", color = Civic.Faint, fontSize = 15.sp)
                }
                inner()
            }
        },
    )
}

@Composable
private fun PayChip(label: String) {
    Text(
        label,
        color = Civic.Navy,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Civic.PayPill)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
