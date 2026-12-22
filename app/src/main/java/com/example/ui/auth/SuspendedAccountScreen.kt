package com.example.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.account.AccountGovernanceRepository
import com.example.data.model.UserProfile
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusRed
import kotlinx.coroutines.launch

/**
 * Native Android port of Web `SuspendedAccountScreen.tsx`.
 * Blocks access when `userProfile.isSuspended == true`, displays the reason,
 * and allows sending suspension queries or unsuspension appeals to Super Admin.
 */
@Composable
fun SuspendedAccountScreen(
    userProfile: UserProfile,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember(context) { AccountGovernanceRepository(context) }
    val scope = rememberCoroutineScope()

    var queryText by remember { mutableStateOf("") }
    var appealNote by remember { mutableStateOf("") }
    var sendingQuery by remember { mutableStateOf(false) }
    var sendingAppeal by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var isFeedbackError by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("suspended_account_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_backpack_logo),
                        contentDescription = "Backpack Logo",
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("BACKPACK", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("suspended_sign_out_button")
                ) {
                    Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sign Out")
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = BackpackStatusRed.copy(alpha = 0.1f)),
                border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.GppBad, contentDescription = null, tint = BackpackStatusRed, modifier = Modifier.size(28.dp))
                        Text(
                            text = "Account Suspended",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp,
                            color = BackpackStatusRed
                        )
                    }
                    Text(
                        text = "Your Backpack account (${userProfile.email}) is currently suspended and cannot access courses, live events, or community tools until reviewed by an administrator.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!userProfile.suspendedReason.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Reason", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BackpackStatusRed)
                                Text(userProfile.suspendedReason, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            feedbackMessage?.let { msg ->
                Surface(
                    color = (if (isFeedbackError) BackpackStatusRed else BackpackStatusGreen).copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        color = if (isFeedbackError) BackpackStatusRed else BackpackStatusGreen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Ask About Your Suspension", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    OutlinedTextField(
                        value = queryText,
                        onValueChange = { queryText = it },
                        placeholder = { Text("Enter your question for the Backpack administration team...") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                sendingQuery = true
                                feedbackMessage = null
                                repo.submitSuspensionQuery(userProfile, queryText)
                                    .onSuccess {
                                        queryText = ""
                                        isFeedbackError = false
                                        feedbackMessage = "Your query has been sent to the Super Admin."
                                    }
                                    .onFailure {
                                        isFeedbackError = true
                                        feedbackMessage = it.message ?: "Could not send your query right now."
                                    }
                                sendingQuery = false
                            }
                        },
                        enabled = !sendingQuery && queryText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (sendingQuery) "Sending..." else "Send Suspension Query")
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Request Account Unsuspension", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    OutlinedTextField(
                        value = appealNote,
                        onValueChange = { appealNote = it },
                        placeholder = { Text("Optional note explaining why your account should be reinstated...") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                sendingAppeal = true
                                feedbackMessage = null
                                repo.requestAccountUnsuspension(userProfile, appealNote)
                                    .onSuccess {
                                        appealNote = ""
                                        isFeedbackError = false
                                        feedbackMessage = "Your unsuspension appeal has been delivered to the Super Admin."
                                    }
                                    .onFailure {
                                        isFeedbackError = true
                                        feedbackMessage = it.message ?: "Could not submit your appeal right now."
                                    }
                                sendingAppeal = false
                            }
                        },
                        enabled = !sendingAppeal,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (sendingAppeal) "Submitting..." else "Request Unsuspension Review")
                    }
                }
            }
        }
    }
}
