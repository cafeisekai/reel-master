import * as SecureStore from 'expo-secure-store';
import { useEffect, useState } from 'react';
import { FlatList, KeyboardAvoidingView, StyleSheet, Text, TextInput, View } from 'react-native';

import { KEY_NAME } from './actions';
import { C } from './theme';
import { Button, s as ui } from './ui';
import { call, describe, parseLinks, watchJobs } from './vps';

export default function Remoter({ onSettings }) {
  const [key, setKey] = useState(undefined);
  const [jobs, setJobs] = useState(null);
  const [state, setState] = useState('Menyambung ke VPS…');
  const [links, setLinks] = useState('');
  const [batch, setBatch] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);

  useEffect(() => {
    SecureStore.getItemAsync(KEY_NAME)
      .then(setKey)
      .catch(() => setKey(null));
  }, []);

  useEffect(() => {
    if (!key) return undefined;
    return watchJobs(key, setJobs, setState);
  }, [key]);

  const add = async () => {
    setBusy(true);
    setResult(null);
    try {
      const { id } = await call(key, '/api/jobs', { links: parseLinks(links), batch: batch.trim() || null });
      setLinks('');
      setBatch('');
      setResult({ text: `Job #${id} masuk antrean.`, color: C.ok });
    } catch (e) {
      setResult({ text: e?.message || String(e), color: C.danger });
    } finally {
      setBusy(false);
    }
  };

  if (key === null) {
    return (
      <View style={ui.center}>
        <Text style={ui.dim}>Simpan kunci Admin dulu.</Text>
        <Button label="Buka pengaturan" onPress={onSettings} />
      </View>
    );
  }

  const header = (
    <View style={s.form}>
      <TextInput
        value={links}
        onChangeText={setLinks}
        placeholder="Tempel link, satu per baris"
        placeholderTextColor={C.dim}
        multiline
        autoCapitalize="none"
        autoCorrect={false}
        style={[ui.input, s.links]}
      />
      <TextInput
        value={batch}
        onChangeText={setBatch}
        placeholder="ID batch (boleh kosong)"
        placeholderTextColor={C.dim}
        autoCapitalize="none"
        autoCorrect={false}
        style={ui.input}
      />
      <Button
        label={busy ? 'Mengirim…' : 'Tambah ke antrean'}
        onPress={add}
        disabled={busy || !key || !parseLinks(links).length}
      />
      {result && <Text style={{ color: result.color }}>{result.text}</Text>}
      {!!state && <Text style={s.dim}>{state}</Text>}
    </View>
  );

  return (
    <KeyboardAvoidingView behavior="padding" style={s.fill}>
      <Text style={s.title}>Remoter</Text>
      <FlatList
        data={jobs || []}
        keyExtractor={(job) => String(job.id)}
        ListHeaderComponent={header}
        ListEmptyComponent={jobs && <Text style={s.empty}>Antrean kosong</Text>}
        keyboardShouldPersistTaps="handled"
        contentContainerStyle={s.content}
        renderItem={({ item }) => {
          const d = describe(item);
          return (
            <View style={s.card}>
              <Text numberOfLines={1} style={s.text}>
                {d.title}
              </Text>
              <Text style={[s.dim, item.status === 'gagal' && { color: C.danger }]}>{d.state}</Text>
              {!!d.note && <Text style={s.dim}>{d.note}</Text>}
            </View>
          );
        }}
      />
    </KeyboardAvoidingView>
  );
}

const s = StyleSheet.create({
  fill: { flex: 1 },
  title: { color: C.text, fontSize: 20, fontWeight: '700', paddingHorizontal: 16, paddingVertical: 14 },
  content: { paddingHorizontal: 12, paddingBottom: 24, gap: 8 },
  form: { gap: 10, marginBottom: 8 },
  links: { minHeight: 96, textAlignVertical: 'top' },
  card: { backgroundColor: C.card, borderRadius: 8, padding: 12, gap: 4 },
  text: { color: C.text, fontWeight: '600' },
  dim: { color: C.dim, fontSize: 12 },
  empty: { color: C.dim, textAlign: 'center', marginTop: 32 },
});
