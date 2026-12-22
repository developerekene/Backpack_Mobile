package com.example.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ParentGuardianInfo
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.ui.theme.BackpackPrimaryBlue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ProfileEditDraft(
    val fullName: String,
    val headline: String,
    val bio: String,
    val phone: String,
    val location: String,
    val country: String,
    val address: String,
    val website: String,
    val cvUrl: String,
    val description: String,
    val motto: String,
    val baseCurrency: String,
    val registrationId: String,
    val accreditingBody: String,
    val parentGuardian: ParentGuardianInfo?
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileSheet(
    userProfile: UserProfile,
    isSaving: Boolean,
    onSave: (ProfileEditDraft) -> Unit,
    onDismiss: () -> Unit
) {
    val isStudent = userProfile.userRole == UserRole.STUDENT
    val isOrg = userProfile.userRole == UserRole.ORGANISATION

    var fullName by remember(userProfile) { mutableStateOf(userProfile.name.ifBlank { userProfile.displayName }) }
    var headline by remember(userProfile) { mutableStateOf(userProfile.headline.orEmpty()) }
    var bio by remember(userProfile) { mutableStateOf(userProfile.bio.orEmpty()) }
    var phone by remember(userProfile) { mutableStateOf(userProfile.phone.orEmpty()) }
    var location by remember(userProfile) { mutableStateOf(userProfile.location.orEmpty()) }
    var country by remember(userProfile) { mutableStateOf(userProfile.country.orEmpty()) }
    var address by remember(userProfile) { mutableStateOf(userProfile.address.orEmpty()) }
    var website by remember(userProfile) { mutableStateOf(userProfile.website.orEmpty()) }
    var cvUrl by remember(userProfile) { mutableStateOf(userProfile.cvUrl.orEmpty()) }

    // Organization-specific fields (matches Web AuthContext.tsx -> personalInformation)
    var description by remember(userProfile) { mutableStateOf(userProfile.description.orEmpty()) }
    var motto by remember(userProfile) { mutableStateOf(userProfile.motto.orEmpty()) }
    var baseCurrency by remember(userProfile) { mutableStateOf(userProfile.baseCurrency.orEmpty().ifBlank { "USD" }) }
    var registrationId by remember(userProfile) { mutableStateOf(userProfile.registrationId.orEmpty()) }
    var accreditingBody by remember(userProfile) { mutableStateOf(userProfile.accreditingBody.orEmpty()) }

    // Student Parent / Guardian fields (matches Web Settings.tsx -> personalInformation.parentGuardian)
    var guardianName by remember(userProfile) { mutableStateOf(userProfile.parentGuardian?.name.orEmpty()) }
    var guardianRel by remember(userProfile) { mutableStateOf(userProfile.parentGuardian?.relationship?.ifBlank { "Parent" } ?: "Parent") }
    var guardianEmail by remember(userProfile) { mutableStateOf(userProfile.parentGuardian?.email.orEmpty()) }
    var guardianPhone by remember(userProfile) { mutableStateOf(userProfile.parentGuardian?.phone.orEmpty()) }
    var guardianAttendance by remember(userProfile) { mutableStateOf(userProfile.parentGuardian?.receiveAttendanceAlerts ?: true) }
    var guardianGrades by remember(userProfile) { mutableStateOf(userProfile.parentGuardian?.receiveGradebookAlerts ?: true) }
    var guardianSummary by remember(userProfile) { mutableStateOf(userProfile.parentGuardian?.receivePerformanceSummaries ?: true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Edit Profile",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Changes sync directly with your Backpack Web & Mobile account.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("edit_profile_close_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close edit profile")
                }
            }

            HorizontalDivider()

            Text(
                text = "Basic Information",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = BackpackPrimaryBlue
            )

            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text(if (isOrg) "Organization / Display Name *" else "Full Name *") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_name_input")
            )

            OutlinedTextField(
                value = headline,
                onValueChange = { headline = it },
                label = { Text("Headline / Title") },
                placeholder = { Text(if (isOrg) "e.g. Accredited STEM Academy" else "e.g. Computer Science Student") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_headline_input")
            )

            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it },
                label = { Text("Bio / About") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_bio_input")
            )

            Text(
                text = "Contact & Location",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = BackpackPrimaryBlue,
                modifier = Modifier.padding(top = 4.dp)
            )

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone Number") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_profile_phone_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("City / Location") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = country,
                    onValueChange = { country = it },
                    label = { Text("Country") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("Street Address") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = website,
                onValueChange = { website = it },
                label = { Text("Website / Portfolio URL") },
                placeholder = { Text("https://...") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (!isOrg) {
                OutlinedTextField(
                    value = cvUrl,
                    onValueChange = { cvUrl = it },
                    label = { Text("CV / Resume Link") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (isOrg) {
                Text(
                    text = "Institution & Compliance Details",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = BackpackPrimaryBlue,
                    modifier = Modifier.padding(top = 4.dp)
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Institution Description") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = motto,
                    onValueChange = { motto = it },
                    label = { Text("Institution Motto") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = baseCurrency,
                        onValueChange = { baseCurrency = it.uppercase().take(5) },
                        label = { Text("Currency") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = registrationId,
                        onValueChange = { registrationId = it },
                        label = { Text("Registration ID") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.4f)
                    )
                }

                OutlinedTextField(
                    value = accreditingBody,
                    onValueChange = { accreditingBody = it },
                    label = { Text("Accrediting Body") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (isStudent) {
                Text(
                    text = "Parent / Guardian Details",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = BackpackPrimaryBlue,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = guardianName,
                        onValueChange = { guardianName = it },
                        label = { Text("Guardian Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.3f)
                    )
                    OutlinedTextField(
                        value = guardianRel,
                        onValueChange = { guardianRel = it },
                        label = { Text("Relationship") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = guardianEmail,
                    onValueChange = { guardianEmail = it },
                    label = { Text("Guardian Email") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = guardianPhone,
                    onValueChange = { guardianPhone = it },
                    label = { Text("Guardian Phone") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                GuardianSwitchRow("Attendance Alerts", guardianAttendance) { guardianAttendance = it }
                GuardianSwitchRow("Gradebook Alerts", guardianGrades) { guardianGrades = it }
                GuardianSwitchRow("Performance Summaries", guardianSummary) { guardianSummary = it }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = {
                    val nowIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.format(Date())
                    val pg = if (isStudent && (guardianName.isNotBlank() || guardianEmail.isNotBlank() || guardianPhone.isNotBlank())) {
                        ParentGuardianInfo(
                            name = guardianName.trim(),
                            relationship = guardianRel.trim().ifBlank { "Parent" },
                            email = guardianEmail.trim(),
                            phone = guardianPhone.trim(),
                            receiveAttendanceAlerts = guardianAttendance,
                            receiveGradebookAlerts = guardianGrades,
                            receivePerformanceSummaries = guardianSummary,
                            confirmedByStudent = true,
                            updatedAt = nowIso
                        )
                    } else null

                    onSave(
                        ProfileEditDraft(
                            fullName = fullName.trim(),
                            headline = headline.trim(),
                            bio = bio.trim(),
                            phone = phone.trim(),
                            location = location.trim(),
                            country = country.trim(),
                            address = address.trim(),
                            website = website.trim(),
                            cvUrl = cvUrl.trim(),
                            description = description.trim(),
                            motto = motto.trim(),
                            baseCurrency = baseCurrency.trim().ifBlank { "USD" },
                            registrationId = registrationId.trim(),
                            accreditingBody = accreditingBody.trim(),
                            parentGuardian = pg
                        )
                    )
                },
                enabled = !isSaving && fullName.trim().isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("edit_profile_save_btn")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save Changes", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun GuardianSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
