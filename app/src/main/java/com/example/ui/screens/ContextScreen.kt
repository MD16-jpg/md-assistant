package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ExecutiveProfile
import com.example.data.MdLanguageStyle
import com.example.ui.DataUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContextScreen(
    profileState: DataUiState<ExecutiveProfile?>,
    onSaveProfile: (
        displayName: String,
        businessName: String,
        goals: String,
        preferences: String,
        languageStyle: MdLanguageStyle
    ) -> Unit
) {
    val loadedProfile = (profileState as? DataUiState.Success)?.data
    var initializedKey by remember { mutableStateOf<String?>(null) }

    var displayName by remember { mutableStateOf("") }
    var businessName by remember { mutableStateOf("") }
    var goals by remember { mutableStateOf("") }
    var preferences by remember { mutableStateOf("") }
    var languageStyle by remember { mutableStateOf(MdLanguageStyle.AUTO) }

    LaunchedEffect(profileState) {
        if (profileState is DataUiState.Success) {
            val sig = "${loadedProfile?.updatedAtMillis}_${loadedProfile?.displayName}_${loadedProfile?.businessName}"
            if (initializedKey != sig) {
                initializedKey = sig
                displayName = loadedProfile?.displayName.orEmpty()
                businessName = loadedProfile?.businessName.orEmpty()
                goals = loadedProfile?.goals.orEmpty()
                preferences = loadedProfile?.preferences.orEmpty()
                languageStyle = loadedProfile?.resolvedLanguageStyle ?: MdLanguageStyle.AUTO
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Executive Context",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "MD applies this silently in every reply without repeating it back to you.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (profileState is DataUiState.Loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .widthIn(max = 700.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (profileState is DataUiState.Error) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = profileState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                // Executive Memory Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "YOUR PROFILE & VOICE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it.take(100) },
                            label = { Text("Your name") },
                            placeholder = { Text("e.g., Dhruv Patel") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("context_name_input")
                        )

                        OutlinedTextField(
                            value = businessName,
                            onValueChange = { businessName = it.take(150) },
                            label = { Text("Business / Role") },
                            placeholder = { Text("e.g., Founder, Textile Export & D2C Brand") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("context_business_input")
                        )

                        OutlinedTextField(
                            value = goals,
                            onValueChange = { goals = it.take(1000) },
                            label = { Text("Current goals & priorities") },
                            placeholder = { Text("e.g., Improve collections, launch Q3 wholesale catalog") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("context_goals_input")
                        )

                        OutlinedTextField(
                            value = preferences,
                            onValueChange = { preferences = it.take(1000) },
                            label = { Text("Communication & formatting preferences") },
                            placeholder = { Text("e.g., INR currency, crisp WhatsApp messages, direct tone") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("context_preferences_input")
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Default language style",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                MdLanguageStyle.entries.forEach { style ->
                                    FilterChip(
                                        selected = languageStyle == style,
                                        onClick = { languageStyle = style },
                                        label = { Text(style.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.testTag("lang_chip_${style.name.lowercase()}")
                                    )
                                }
                            }
                            Text(
                                text = languageStyle.hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Button(
                            onClick = {
                                onSaveProfile(
                                    displayName,
                                    businessName,
                                    goals,
                                    preferences,
                                    languageStyle
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("save_context_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save Executive Context")
                        }
                    }
                }

                // Private On-Device Storage Info Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Private Personal Mode",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "No login required. Your conversations, saved briefs, and executive context are stored privately on this device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
