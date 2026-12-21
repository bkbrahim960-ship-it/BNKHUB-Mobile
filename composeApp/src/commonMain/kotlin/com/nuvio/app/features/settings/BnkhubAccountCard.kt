package com.nuvio.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.ui.BnkhubGlass
import com.nuvio.app.core.ui.bnkhubGlass
import com.nuvio.app.core.ui.bnkhubGlassCard
import com.nuvio.app.features.auth.AuthRequests
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.compose_auth_sign_in
import nuvio.composeapp.generated.resources.compose_auth_sign_in_subtitle
import nuvio.composeapp.generated.resources.compose_settings_page_account
import nuvio.composeapp.generated.resources.settings_account_status_signed_in
import org.jetbrains.compose.resources.stringResource

/**
 * BNKHUB account card shown at the very top of Settings: the single, obvious place to sign in
 * with the Supabase email/password account, or jump to the Account page when already signed in.
 */
@Composable
internal fun BnkhubAccountCard(
    isTablet: Boolean,
    onAccountClick: () -> Unit,
) {
    val authState by AuthRepository.state.collectAsStateWithLifecycle()
    val signedInEmail = (authState as? AuthState.Authenticated)
        ?.takeUnless { it.isAnonymous }
        ?.email
    val isSignedIn = !signedInEmail.isNullOrBlank()
    val shape = RoundedCornerShape(if (isTablet) 22.dp else 24.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .bnkhubGlassCard(shape = shape, glowRadius = 20.dp, backgroundAlpha = 0.90f)
            .then(
                if (isSignedIn) {
                    Modifier.clickable(role = Role.Button, onClick = onAccountClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .then(
                            if (isSignedIn) {
                                Modifier.bnkhubGlass(CircleShape, glowRadius = 8.dp)
                            } else {
                                Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.07f), CircleShape)
                                    .border(
                                        1.dp,
                                        BnkhubGlass.Purple.copy(alpha = 0.45f),
                                        CircleShape,
                                    )
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = if (isSignedIn) Color.White else BnkhubGlass.PurpleSoft,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = if (isSignedIn) {
                            stringResource(Res.string.compose_settings_page_account)
                        } else {
                            stringResource(Res.string.compose_auth_sign_in)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isSignedIn) {
                            signedInEmail.orEmpty()
                        } else {
                            stringResource(Res.string.compose_auth_sign_in_subtitle)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD3C0E2),
                        maxLines = if (isSignedIn) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isSignedIn) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
                        .border(
                            1.dp,
                            Color.White.copy(alpha = 0.10f),
                            RoundedCornerShape(14.dp),
                        )
                        .clickable(role = Role.Button, onClick = onAccountClick)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.settings_account_status_signed_in),
                        style = MaterialTheme.typography.labelLarge,
                        color = BnkhubGlass.PurpleSoft,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(Res.string.compose_settings_page_account),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .bnkhubGlass(RoundedCornerShape(16.dp), glowRadius = 14.dp)
                        .clickable(role = Role.Button, onClick = AuthRequests::request),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Login,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = stringResource(Res.string.compose_auth_sign_in),
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact account / sign-in entry pinned to the bottom of the tablet Settings sidebar.
 */
@Composable
internal fun TabletSidebarAccountCard(
    onOpenAccount: () -> Unit,
) {
    val authState by AuthRepository.state.collectAsStateWithLifecycle()
    val email = (authState as? AuthState.Authenticated)
        ?.takeUnless { it.isAnonymous }
        ?.email
    val isSignedIn = !email.isNullOrBlank()
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .then(
                if (isSignedIn) {
                    Modifier
                        .bnkhubGlassCard(shape = shape, glowRadius = 12.dp, backgroundAlpha = 0.92f)
                        .clickable(role = Role.Button, onClick = onOpenAccount)
                } else {
                    Modifier
                        .bnkhubGlass(shape = shape, glowRadius = 10.dp)
                        .clickable(role = Role.Button, onClick = AuthRequests::request)
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (isSignedIn) Icons.Rounded.Person else Icons.AutoMirrored.Rounded.Login,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isSignedIn) {
                        stringResource(Res.string.settings_account_status_signed_in)
                    } else {
                        stringResource(Res.string.compose_auth_sign_in)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isSignedIn) {
                    Text(
                        text = email.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFE1CFEE),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
