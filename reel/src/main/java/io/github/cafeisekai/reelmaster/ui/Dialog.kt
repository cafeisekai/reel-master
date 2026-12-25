package io.github.cafeisekai.reelmaster.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Konfirmasi. [bahaya] mewarnai tombol merah untuk hal yang tidak bisa dibatalkan. */
@Composable
fun DialogYakin(judul: String, teks: String, tombol: String, bahaya: Boolean = false, sibuk: Boolean = false, saatTutup: () -> Unit, saatYa: () -> Unit) =
    AlertDialog(
        onDismissRequest = { if (!sibuk) saatTutup() },
        title = { Text(judul) },
        text = { Text(teks) },
        confirmButton = {
            Button(
                onClick = saatYa, enabled = !sibuk,
                colors = if (bahaya) ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
            ) { Text(if (sibuk) "Tunggu…" else tombol) }
        },
        dismissButton = { TextButton(onClick = saatTutup, enabled = !sibuk) { Text("Batal") } },
    )

/** Satu isian teks. [periksa] mengembalikan pesan salah atau null. */
@Composable
fun DialogTeks(
    judul: String, awal: String = "", label: String = "Nama", tombol: String = "Simpan", rahasia: Boolean = false,
    galat: String? = null, sibuk: Boolean = false, periksa: (String) -> String? = { null }, saatTutup: () -> Unit, saatSimpan: (String) -> Unit,
) {
    var isi by remember { mutableStateOf(TextFieldValue(awal, TextRange(0, awal.length))) }
    val salah = if (isi.text.isBlank()) null else periksa(isi.text)
    val boleh = isi.text.isNotBlank() && salah == null && !sibuk
    val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { fokus.requestFocus() }
    AlertDialog(
        onDismissRequest = { if (!sibuk) saatTutup() },
        title = { Text(judul) },
        text = {
            OutlinedTextField(
                isi, { isi = it }, Modifier.fillMaxWidth().focusRequester(fokus), label = { Text(label) }, singleLine = true,
                isError = salah != null || galat != null,
                supportingText = (salah ?: galat)?.let { { Text(it) } },
                visualTransformation = if (rahasia) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (boleh) saatSimpan(isi.text.trim()) }),
            )
        },
        confirmButton = { Button(onClick = { saatSimpan(isi.text.trim()) }, enabled = boleh) { Text(if (sibuk) "Tunggu…" else tombol) } },
        dismissButton = { TextButton(onClick = saatTutup, enabled = !sibuk) { Text("Batal") } },
    )
}

/** Lembar bawah dengan judul. Isinya sudah aman dari bilah navigasi dan papan ketik. */
@Composable
fun Lembar(judul: String?, saatTutup: () -> Unit, isi: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(onDismissRequest = saatTutup, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
            if (judul != null) Text(judul, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            isi()
        }
    }
