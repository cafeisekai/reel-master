import { useCallback, useEffect, useState } from 'react';
import { Alert, Modal, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import { C } from './theme';
import { Button, s as ui } from './ui';
import { call } from './vps';

const TOOLS = ['otomatis', 'aria2', 'yt-dlp'];
const EMPTY = { id: null, name: '', domain: '', tool: 'otomatis', connections: '8', headers: '', cookie: '' };

/** Config sumber per domain. Isi header dan cookie hanya dikirim ke VPS, tidak pernah dibaca balik. */
export default function Sources({ apiKey, onClose }) {
  const [list, setList] = useState([]);
  const [form, setForm] = useState(EMPTY);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);

  const run = useCallback(
    async (path, body) => {
      setBusy(true);
      setResult(null);
      try {
        setList((await call(apiKey, path, body)).sources);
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
    run('/api/sources');
  }, [run]);

  const set = (key) => (value) => setForm((f) => ({ ...f, [key]: value }));

  const save = async () => {
    const body = { ...form, connections: Number(form.connections) || 0 };
    if (await run('/api/sources', body)) {
      setForm(EMPTY);
      setResult({ text: 'Config tersimpan.', color: C.ok });
    }
  };

  const edit = (x) => {
    setResult(null);
    setForm({ ...EMPTY, id: x.id, name: x.name, domain: x.domain, tool: x.tool, connections: String(x.connections) });
  };

  const remove = (x) =>
    Alert.alert(`Hapus config ${x.name}?`, 'Header dan cookie-nya ikut dibuang dari VPS.', [
      { text: 'Tidak', style: 'cancel' },
      {
        text: 'Hapus',
        style: 'destructive',
        onPress: async () => {
          if (await run(`/api/sources/${x.id}/hapus`, {})) setForm(EMPTY);
        },
      },
    ]);

  const input = (key, placeholder, more) => (
    <TextInput
      value={form[key]}
      onChangeText={set(key)}
      placeholder={placeholder}
      placeholderTextColor={C.dim}
      autoCapitalize="none"
      autoCorrect={false}
      style={ui.input}
      {...more}
    />
  );

  return (
    <Modal animationType="slide" onRequestClose={onClose}>
      <SafeAreaProvider>
        <SafeAreaView style={ui.screen}>
          <ScrollView contentContainerStyle={s.content} keyboardShouldPersistTaps="handled">
            <Text style={s.title}>Config sumber</Text>
            <Text style={s.dim}>
              Link langsung, situs yt-dlp, dan remote rclone sudah jalan tanpa config. Tambahkan hanya untuk situs yang
              perlu header, cookie, atau jumlah koneksi khusus.
            </Text>
            {list.map((x) => (
              <View key={x.id} style={s.card}>
                <Text style={s.text}>{x.name}</Text>
                <Text style={s.dim}>
                  {x.domain} · {x.tool} · {x.connections} koneksi
                  {x.headers.length ? ` · header: ${x.headers.join(', ')}` : ''}
                  {x.cookie ? ' · cookie tersimpan' : ''}
                </Text>
                <View style={s.row}>
                  <Pressable onPress={() => edit(x)} disabled={busy} style={s.chip}>
                    <Text style={s.chipText}>Ubah</Text>
                  </Pressable>
                  <Pressable onPress={() => remove(x)} disabled={busy} style={s.chip}>
                    <Text style={[s.chipText, { color: C.danger }]}>Hapus</Text>
                  </Pressable>
                </View>
              </View>
            ))}
            {result && <Text style={{ color: result.color }}>{result.text}</Text>}
            <Text style={s.text}>{form.id ? 'Ubah config' : 'Tambah config'}</Text>
            {input('name', 'Nama')}
            {input('domain', 'Domain, misalnya contoh.com')}
            <View style={s.row}>
              {TOOLS.map((t) => (
                <Pressable key={t} onPress={() => set('tool')(t)} style={[s.chip, form.tool === t && s.on]}>
                  <Text style={s.chipText}>{t}</Text>
                </Pressable>
              ))}
            </View>
            <Text style={s.dim}>Jumlah koneksi (1–16)</Text>
            {input('connections', '8', { keyboardType: 'number-pad' })}
            {input('headers', form.id ? 'Header (kosong = tetap yang lama)' : 'Header, satu per baris: Nama: nilai', {
              multiline: true,
              style: [ui.input, s.multi],
            })}
            {input('cookie', form.id ? 'Cookie (kosong = tetap yang lama)' : 'Cookie: a=1; b=2', {
              secureTextEntry: true,
            })}
            <Button label={busy ? 'Menghubungi VPS…' : 'Simpan config'} onPress={save} disabled={busy || !form.name.trim() || !form.domain.trim()} />
            {!!form.id && <Button label="Batal ubah" onPress={() => setForm(EMPTY)} />}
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
  chip: { paddingVertical: 6, paddingHorizontal: 12, borderRadius: 6, borderWidth: 1, borderColor: C.dim },
  on: { backgroundColor: C.accent, borderColor: C.accent },
  chipText: { color: C.text, fontSize: 13, fontWeight: '600' },
  multi: { minHeight: 72, textAlignVertical: 'top' },
});
