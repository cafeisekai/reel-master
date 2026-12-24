import { useCallback, useEffect, useState } from 'react';
import { Alert, Modal, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import { C } from './theme';
import { Button, s as ui } from './ui';
import { call } from './vps';

/** Akun IA: kunci hanya dikirim ke VPS; yang tampil cuma 4 huruf terakhir access key. */
export default function Accounts({ apiKey, onClose }) {
  const [data, setData] = useState(null);
  const [access, setAccess] = useState('');
  const [secret, setSecret] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);

  const run = useCallback(
    async (path, body) => {
      setBusy(true);
      setResult(null);
      try {
        const out = await call(apiKey, path, body);
        setData(out);
        if (out.message) setResult({ text: out.message, color: C.ok });
        return true;
      } catch (e) {
        setResult({ text: e?.message || String(e), color: C.danger });
        return false;
      } finally {
        setBusy(false);
      }
    },
    [apiKey]
  );

  useEffect(() => {
    run('/api/accounts');
  }, [run]);

  const add = async () => {
    if (await run('/api/accounts', { access: access.trim(), secret: secret.trim() })) {
      setAccess('');
      setSecret('');
      setResult({ text: 'Akun tersimpan.', color: C.ok });
    }
  };

  const remove = (a) =>
    Alert.alert(`Hapus akun ••••${a.last4}?`, 'Kuncinya dibuang dari VPS. File di IA tidak terhapus.', [
      { text: 'Tidak', style: 'cancel' },
      { text: 'Hapus', style: 'destructive', onPress: () => run(`/api/accounts/${a.id}/hapus`, {}) },
    ]);

  const list = data?.accounts || [];
  const act = (label, onPress, danger) => (
    <Pressable key={label} onPress={onPress} disabled={busy} style={s.act} hitSlop={6}>
      <Text style={[s.actText, danger && { color: C.danger }]}>{label}</Text>
    </Pressable>
  );

  return (
    <Modal animationType="slide" onRequestClose={onClose}>
      <SafeAreaProvider>
        <SafeAreaView style={ui.screen}>
          <ScrollView contentContainerStyle={s.content} keyboardShouldPersistTaps="handled">
            <Text style={s.title}>Akun IA</Text>
            {!!data?.blocked && (
              <View style={s.card}>
                <Text style={{ color: C.danger }}>Upload dihentikan karena IA menolak.</Text>
                <Text style={s.dim}>{data.blocked}</Text>
                <Button label="Buka upload lagi" onPress={() => run('/api/upload/buka', {})} disabled={busy} />
              </View>
            )}
            {list.map((a, i) => (
              <View key={a.id} style={s.card}>
                <Text style={s.text}>
                  {a.name || 'Belum dites'} · ••••{a.last4}
                </Text>
                <Text style={s.dim}>{i === 0 ? 'Akun utama' : `Cadangan ke-${i}`}</Text>
                <View style={s.row}>
                  {act('Tes', () => run(`/api/accounts/${a.id}/tes`, {}))}
                  {i > 0 && act('Jadikan utama', () => run(`/api/accounts/${a.id}/utama`, {}))}
                  {i > 0 && act('Naik', () => run(`/api/accounts/${a.id}/naik`, {}))}
                  {i < list.length - 1 && act('Turun', () => run(`/api/accounts/${a.id}/turun`, {}))}
                  {list.length > 1 && act('Hapus', () => remove(a), true)}
                </View>
              </View>
            ))}
            {busy && <Text style={s.dim}>Menghubungi VPS…</Text>}
            {result && <Text style={{ color: result.color }}>{result.text}</Text>}
            <Text style={s.text}>Tambah akun</Text>
            <TextInput
              value={access}
              onChangeText={setAccess}
              placeholder="Access key"
              placeholderTextColor={C.dim}
              autoCapitalize="none"
              autoCorrect={false}
              style={ui.input}
            />
            <TextInput
              value={secret}
              onChangeText={setSecret}
              placeholder="Secret key"
              placeholderTextColor={C.dim}
              autoCapitalize="none"
              autoCorrect={false}
              secureTextEntry
              style={ui.input}
            />
            <Button label="Simpan akun" onPress={add} disabled={busy || !access.trim() || !secret.trim()} />
            <Button label="Tutup" onPress={onClose} />
          </ScrollView>
        </SafeAreaView>
      </SafeAreaProvider>
    </Modal>
  );
}

const s = StyleSheet.create({
  content: { padding: 16, gap: 10 },
  title: { color: C.text, fontSize: 20, fontWeight: '700' },
  card: { backgroundColor: C.card, borderRadius: 8, padding: 12, gap: 6 },
  text: { color: C.text, fontWeight: '600' },
  dim: { color: C.dim, fontSize: 12 },
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  act: { paddingVertical: 6, paddingHorizontal: 12, borderRadius: 6, borderWidth: 1, borderColor: C.dim },
  actText: { color: C.text, fontSize: 13, fontWeight: '600' },
});
