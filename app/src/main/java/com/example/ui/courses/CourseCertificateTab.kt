package com.example.ui.courses

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.theme.BackpackPrimaryBlue
import com.example.ui.theme.BackpackStatusGreen
import com.example.ui.theme.BackpackStatusRed
import com.example.util.WebPortalLauncher
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Course Certificate tab:
 * - Student view (`!canEditCertificate`): Disabled / Locked (<100%) / Unlocked (100%) with rendered Certificate Preview + PNG download.
 * - Instructor / Organization view (`canEditCertificate`): Certificate status, Web portal redirect for creating/editing certificates,
 *   plus live Certificate Preview and PNG download when enabled.
 */
fun LazyListScope.courseCertificateTab(
    course: CourseItem,
    userProfile: UserProfile?,
    userProgress: UserProgress?,
    organizations: List<Organization>,
    canEditCertificate: Boolean,
    onShowMessage: (String) -> Unit
) {
    item(key = "course_certificate_root_${course.id}") {
        CourseCertificateSection(
            course = course,
            userProfile = userProfile,
            userProgress = userProgress,
            organizations = organizations,
            canEditCertificate = canEditCertificate,
            onShowMessage = onShowMessage
        )
    }
}

@Composable
private fun CourseCertificateSection(
    course: CourseItem,
    userProfile: UserProfile?,
    userProgress: UserProgress?,
    organizations: List<Organization>,
    canEditCertificate: Boolean,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val resolvedOrgName = remember(course, organizations) {
        organizations.firstOrNull {
            it.id == course.orgId || it.ownerId == course.orgId || "org_${it.ownerId}" == course.orgId
        }?.name ?: "Organization Name"
    }

    val initialConfig = remember(course.id, course.certificateConfig, resolvedOrgName) {
        course.certificateConfig ?: CertificateConfig(
            enabled = false,
            customText = "Certificate of Completion",
            orgName = resolvedOrgName,
            qualificationTitle = course.qualificationTitle ?: "Certificate of Completion",
            themeColor = "#4f46e5",
            textColor = "#0f172a",
            layout = "classic"
        )
    }

    val progressPct = remember(course, userProgress) {
        course.calculateProgressPercent(userProgress).roundToInt().coerceIn(0, 100)
    }
    val studentName = userProfile?.name?.ifBlank { null } ?: userProfile?.displayName?.ifBlank { null } ?: "Student"
    val dateIssued = remember(canEditCertificate, progressPct) {
        if (!canEditCertificate && progressPct >= 100) {
            SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(Date())
        } else {
            "[Date of Issue]"
        }
    }
    val certId = remember(course.id, userProfile?.userId, canEditCertificate) {
        if (!canEditCertificate) {
            val cPart = course.id.take(6).uppercase().ifBlank { "COURSE" }
            val uPart = (userProfile?.userId ?: "USER").take(6).uppercase()
            "CERT-$cPart-$uPart"
        } else {
            "CERT-[ID]"
        }
    }

    // --- STRICT STUDENT VIEW (Never renders editor or management controls) ---
    if (!canEditCertificate) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!initialConfig.enabled) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WorkspacePremium,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Certificates Not Enabled",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Certificates are not enabled for this course.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                return@Column
            }

            if (progressPct < 100) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("certificate_locked_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = BackpackStatusRed.copy(alpha = 0.08f)),
                    border = BorderStroke(1.dp, BackpackStatusRed.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            color = BackpackStatusRed.copy(alpha = 0.15f),
                            shape = CircleShape,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Certificate Locked",
                                    tint = BackpackStatusRed,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Text(
                            text = "Certificate Locked",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = BackpackStatusRed
                        )
                        Text(
                            text = "You must complete 100% of the course to access your certificate.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        LinearProgressIndicator(
                            progress = { (progressPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(6.dp)),
                            color = BackpackStatusRed,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        Text(
                            text = "$progressPct% Completed",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = BackpackStatusRed
                        )
                    }
                }
                return@Column
            }

            // Unlocked Certificate!
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = BackpackStatusGreen.copy(alpha = 0.1f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WorkspacePremium,
                            contentDescription = null,
                            tint = BackpackStatusGreen,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Certificate Earned!",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = BackpackStatusGreen
                            )
                            Text(
                                text = "Congratulations on completing 100% of ${course.title}.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val savedMsg = saveCertificateImageToDevice(
                                context = context,
                                config = initialConfig,
                                courseTitle = course.title,
                                fallbackOrgName = resolvedOrgName,
                                recipientName = studentName,
                                dateIssued = dateIssued,
                                certId = certId
                            )
                            onShowMessage(savedMsg)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BackpackStatusGreen),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("download_certificate_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Download Certificate (PNG)", fontWeight = FontWeight.Bold)
                    }
                }
            }

            CertificateVisualPreview(
                config = initialConfig,
                courseTitle = course.title,
                fallbackOrgName = resolvedOrgName,
                recipientName = studentName,
                dateIssued = dateIssued,
                certId = certId
            )
        }
        return
    }

    // --- INSTRUCTOR / ORGANIZATION VIEW (Creation & design editing restricted to Web) ---
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("certificate_web_only_management_card"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WorkspacePremium,
                        contentDescription = null,
                        tint = if (initialConfig.enabled) BackpackStatusGreen else BackpackPrimaryBlue,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Course Certificate",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp
                    )
                    Surface(
                        color = if (initialConfig.enabled) BackpackStatusGreen.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (initialConfig.enabled) "ENABLED" else "DISABLED",
                            color = if (initialConfig.enabled) BackpackStatusGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = if (initialConfig.enabled) {
                        "Students unlock and download this certificate at 100% completion. Certificate creation and design customization are managed on the Backpack Web Portal."
                    } else {
                        "Certificates are not enabled for this course yet. Create and configure course certificates on the Backpack Web Portal."
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = {
                        WebPortalLauncher.openUrlInBrowser(context, "https://backpack-edu.com/course/${course.id}")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BackpackPrimaryBlue),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("certificate_manage_web_btn")
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (initialConfig.enabled) "Manage Certificate on Web" else "Create Certificate on Web",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (initialConfig.enabled) {
                    OutlinedButton(
                        onClick = {
                            val savedMsg = saveCertificateImageToDevice(
                                context = context,
                                config = initialConfig,
                                courseTitle = course.title,
                                fallbackOrgName = resolvedOrgName,
                                recipientName = "[Student Name]",
                                dateIssued = dateIssued,
                                certId = certId
                            )
                            onShowMessage(savedMsg)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("download_certificate_btn")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Download Certificate (PNG)", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (initialConfig.enabled) {
            Text(
                text = "Certificate Preview",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            CertificateVisualPreview(
                config = initialConfig,
                courseTitle = course.title,
                fallbackOrgName = resolvedOrgName,
                recipientName = "[Student Name]",
                dateIssued = dateIssued,
                certId = certId
            )
        }
    }
}

@Composable
private fun CertificateVisualPreview(
    config: CertificateConfig,
    courseTitle: String,
    fallbackOrgName: String,
    recipientName: String,
    dateIssued: String,
    certId: String
) {
    val accentColor = parseHexColor(config.themeColor, BackpackPrimaryBlue)
    val layout = config.layout.lowercase()
    val isDarkElegant = layout == "elegant" || layout == "executive"
    val isModern = layout == "modern"
    val isMinimal = layout == "minimal"
    val isCreative = layout == "creative"
    val isClassicSerif = layout == "classic" || layout == "academic" || isDarkElegant

    val cardBg = when {
        isDarkElegant -> Color(0xFF0F172A)
        isCreative -> accentColor.copy(alpha = 0.06f)
        else -> Color(0xFFFFFDF9)
    }
    val primaryText = if (isDarkElegant) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val secondaryText = if (isDarkElegant) Color(0xFFCBD5E1) else Color(0xFF475569)
    val headingFont = if (isClassicSerif) FontFamily.Serif else FontFamily.SansSerif
    val orgTitle = config.orgName?.ifBlank { null } ?: fallbackOrgName
    val qualTitle = config.qualificationTitle?.ifBlank { null } ?: courseTitle

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("certificate_preview_card"),
        shape = RoundedCornerShape(if (isCreative) 22.dp else 16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(if (isMinimal) 1.dp else if (isCreative) 2.5.dp else 3.dp, accentColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Modern side accent bar
            if (isModern) {
                Box(
                    modifier = Modifier
                        .width(10.dp)
                        .matchParentSize()
                        .background(accentColor)
                        .align(Alignment.CenterStart)
                )
            }
            // Creative top accent ribbon
            if (isCreative) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .background(accentColor)
                        .align(Alignment.TopCenter)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (isModern) 26.dp else 20.dp,
                        end = 20.dp,
                        top = if (isCreative) 26.dp else 22.dp,
                        bottom = 20.dp
                    )
                    .then(
                        if (!isMinimal && !isModern) {
                            Modifier
                                .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .padding(16.dp)
                        } else Modifier
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header crest / emblem
                Icon(
                    imageVector = Icons.Default.WorkspacePremium,
                    contentDescription = "Certificate emblem",
                    tint = accentColor,
                    modifier = Modifier.size(34.dp)
                )

                Text(
                    text = orgTitle.uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.6.sp,
                    color = accentColor,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = config.customText.ifBlank { "Certificate of Completion" },
                    fontFamily = headingFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    color = primaryText,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "THIS IS TO CERTIFY THAT",
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    color = secondaryText
                )

                Text(
                    text = recipientName,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontStyle = FontStyle.Italic,
                    fontSize = 22.sp,
                    color = accentColor,
                    textAlign = TextAlign.Center
                )

                HorizontalDivider(
                    modifier = Modifier.width(160.dp),
                    color = accentColor.copy(alpha = 0.4f)
                )

                Text(
                    text = "has successfully completed all requirements for",
                    fontSize = 12.sp,
                    color = secondaryText,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = qualTitle,
                    fontFamily = headingFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = primaryText,
                    textAlign = TextAlign.Center
                )

                config.gradeLevel?.ifBlank { null }?.let { grade ->
                    Surface(
                        color = accentColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = grade,
                            color = accentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Footer row: Signature + Seal + Date / ID
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (!config.signatureUrl.isNullOrBlank()) {
                            BackpackImagePreview(
                                imageUrl = config.signatureUrl,
                                contentDescription = "Authorized signature",
                                modifier = Modifier
                                    .width(80.dp)
                                    .height(34.dp)
                            )
                        } else {
                            Text(
                                text = orgTitle.take(14),
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 13.sp,
                                color = primaryText
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.width(86.dp),
                            color = secondaryText.copy(alpha = 0.5f)
                        )
                        Text("Authorized Sign", fontSize = 9.sp, color = secondaryText)
                    }

                    if (!config.authorizedSealUrl.isNullOrBlank()) {
                        BackpackImagePreview(
                            imageUrl = config.authorizedSealUrl,
                            contentDescription = "Official seal",
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = dateIssued,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        HorizontalDivider(
                            modifier = Modifier.width(86.dp),
                            color = secondaryText.copy(alpha = 0.5f)
                        )
                        Text("ID: $certId", fontSize = 9.sp, color = secondaryText)
                    }
                }
            }
        }
    }
}

private fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching {
        Color(android.graphics.Color.parseColor(hex.trim()))
    }.getOrDefault(fallback)
}

/**
 * Renders a crisp high-resolution PNG certificate via Android Canvas and saves it
 * to Pictures/Backpack via MediaStore (zero runtime permissions on Android 10+).
 */
private fun saveCertificateImageToDevice(
    context: Context,
    config: CertificateConfig,
    courseTitle: String,
    fallbackOrgName: String,
    recipientName: String,
    dateIssued: String,
    certId: String
): String {
    return try {
        val width = 1600
        val height = 1130
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val layout = config.layout.lowercase()
        val isDarkElegant = layout == "elegant" || layout == "executive"
        val isModern = layout == "modern"
        val isCreative = layout == "creative"
        val isMinimal = layout == "minimal"
        val accentInt = runCatching {
            android.graphics.Color.parseColor(config.themeColor.ifBlank { "#4f46e5" })
        }.getOrDefault(android.graphics.Color.parseColor("#4f46e5"))

        val bgInt = if (isDarkElegant) android.graphics.Color.parseColor("#0F172A")
        else android.graphics.Color.parseColor("#FFFDF9")
        val textPrimaryInt = if (isDarkElegant) android.graphics.Color.parseColor("#F8FAFC")
        else android.graphics.Color.parseColor("#0F172A")
        val textSecondaryInt = if (isDarkElegant) android.graphics.Color.parseColor("#CBD5E1")
        else android.graphics.Color.parseColor("#475569")

        canvas.drawColor(bgInt)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            style = Paint.Style.STROKE
            strokeWidth = if (isMinimal) 8f else 18f
        }
        canvas.drawRect(RectF(36f, 36f, width - 36f, height - 36f), borderPaint)

        if (!isMinimal) {
            val innerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentInt
                alpha = 90
                style = Paint.Style.STROKE
                strokeWidth = 4f
            }
            canvas.drawRect(RectF(62f, 62f, width - 62f, height - 62f), innerBorderPaint)
        }

        if (isModern) {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentInt
                style = Paint.Style.FILL
            }
            canvas.drawRect(RectF(36f, 36f, 92f, height - 36f), barPaint)
        } else if (isCreative) {
            val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentInt
                style = Paint.Style.FILL
            }
            canvas.drawRect(RectF(36f, 36f, width - 36f, 84f), ribbonPaint)
        }

        val cx = width / 2f
        val orgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            textAlign = Paint.Align.CENTER
            textSize = 34f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val orgTitle = (config.orgName?.ifBlank { null } ?: fallbackOrgName).uppercase()
        canvas.drawText(orgTitle, cx, 185f, orgPaint)

        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimaryInt
            textAlign = Paint.Align.CENTER
            textSize = 66f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText(config.customText.ifBlank { "Certificate of Completion" }, cx, 295f, headingPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondaryInt
            textAlign = Paint.Align.CENTER
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText("THIS IS TO CERTIFY THAT", cx, 385f, subPaint)

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            textAlign = Paint.Align.CENTER
            textSize = 82f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
        }
        canvas.drawText(recipientName, cx, 505f, namePaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentInt
            alpha = 130
            strokeWidth = 3f
        }
        canvas.drawLine(cx - 280f, 540f, cx + 280f, 540f, linePaint)

        canvas.drawText("has successfully completed all requirements for", cx, 625f, subPaint)

        val coursePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimaryInt
            textAlign = Paint.Align.CENTER
            textSize = 48f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val qualTitle = config.qualificationTitle?.ifBlank { null } ?: courseTitle
        canvas.drawText(qualTitle.take(48), cx, 715f, coursePaint)

        config.gradeLevel?.ifBlank { null }?.let { grade ->
            val gradePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentInt
                textAlign = Paint.Align.CENTER
                textSize = 32f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(grade, cx, 785f, gradePaint)
        }

        // Footer left (Authorized sign) & right (Date / ID)
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimaryInt
            textAlign = Paint.Align.CENTER
            textSize = 30f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }
        val footerLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondaryInt
            textAlign = Paint.Align.CENTER
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        val leftX = 390f
        val rightX = width - 390f
        canvas.drawText(orgTitle.take(18), leftX, 935f, footerPaint)
        canvas.drawLine(leftX - 160f, 955f, leftX + 160f, 955f, linePaint)
        canvas.drawText("Authorized Signature", leftX, 995f, footerLabelPaint)

        canvas.drawText(dateIssued, rightX, 935f, footerPaint)
        canvas.drawLine(rightX - 160f, 955f, rightX + 160f, 955f, linePaint)
        canvas.drawText("Certificate ID: $certId", rightX, 995f, footerLabelPaint)

        val fileName = "Backpack_Certificate_${certId}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Backpack")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                bitmap.recycle()
                return "Certificate saved to Pictures/Backpack/$fileName"
            }
        }
        val fallbackFile = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.cacheDir, fileName)
        FileOutputStream(fallbackFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        "Certificate saved as $fileName"
    } catch (e: Exception) {
        "Could not save certificate: ${e.message ?: "unknown error"}"
    }
}
