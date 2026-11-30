package com.hobbytrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hobbytrack.app.HobbyTrackApp
import com.hobbytrack.app.R
import com.hobbytrack.app.data.TokenCategory
import com.hobbytrack.app.tokens.TokenPeriod
import java.time.LocalDate

/**
 * Экран «Токены» (FR-7.5): по категории «доступно сейчас / из них сгорит 28-го»,
 * кнопка «потратил» с выбором количества, индикатор накопленной дроби общего пула.
 */
@Composable
fun TokensScreen(app: HobbyTrackApp) {
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var expiringCount by remember { mutableStateOf(0) }
    var expiringDay by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(tick) {
        val now = System.currentTimeMillis()
        val map = LinkedHashMap<String, Double>()
        for (c in TokenCategory.ALL + TokenCategory.COMMON) map[c] = app.repo.balance(c, now)
        snapshot = map
        val soon = app.repo.expiringSoon(LocalDate.now())
        expiringCount = soon.sumOf { it.leftAmount.toInt() }
        expiringDay = soon.firstOrNull()?.let {
            java.time.Instant.ofEpochMilli(it.expiresAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
        } ?: ""
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text(stringResource(R.string.tokens_title), style = MaterialTheme.typography.headlineMedium) }
        if (expiringCount > 0) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.token_expire_warning, expiringCount, expiringDay),
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        item {
            // Общий пул: дробная часть копится до целого (FR-4.3/FR-7.4)
            val common = snapshot[TokenCategory.COMMON] ?: 0.0
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.token_pool_common), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text("${TokenPeriod.spendable(common)} доступно", style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.token_fraction, TokenPeriod.fraction(common)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        for (c in TokenCategory.ALL) {
            item(key = c) {
                val bal = snapshot[c] ?: 0.0
                val spendable = TokenPeriod.spendable(bal)
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(categoryLabel(c), style = MaterialTheme.typography.titleMedium)
                            // «доступно сейчас / из них сгорит 28-го» (FR-7.5)
                            Text(stringResource(R.string.token_available, spendable, TokenPeriod.PERIOD_DAY), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    // Списание FIFO из старейшей партии (FR-7.3)
                                    app.repo.spendTokens(c, 1)
                                    tick++
                                }
                            },
                            enabled = spendable > 0,
                        ) { Text(stringResource(R.string.token_spent_btn)) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
