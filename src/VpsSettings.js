import * as SecureStore from 'expo-secure-store';
import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, TextInput, View } from 'react-native';

import { VPS_NAME } from './actions';
import { C } from './theme';
import { Button, s as ui } from './ui';
import { call, cleanBase, setBase, VPS } from './vps';

const gb = (n) => `${(n / 1e9).toFixed(1)} GB`;
const asText = (list) => list.map((p) => ({ ...p, crf: String(p.crf), mbr: String(p.mbr) }));

/** Pengaturan VPS: alamat, keadaan mesin dan disk, profil encode. */
export default function VpsSettings({ apiKey }) {
  const [address, setAddress] = useState('');
  const [status, setStatus] = useState(null);
  const [profiles, setProfiles] = useState([]);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);

  const attempt = useCallback(async (work) => {
    setBusy(true);
    setResult(null);
    try {
      await work();
    } catch (e) {
      setResult({ text: e?.message || String(e), color: C.danger });
    } finally {
      setBusy(false);
    }
  }, []);

  const load = useCallback(async () => {
    setStatus(null);
    setProfiles([]);
    setStatus(await call(apiKey, '/api/status'));
    setProfiles(asText((await call(apiKey, '/api/profiles')).profiles));
  }, [apiKey]);

  useEffect(() => {
    attempt(async () => {
      const saved = await SecureStore.getItemAsync(VPS_NAME);
      setBase(saved);
      setAddress(saved || VPS);
      await load();
    });
  }, [attempt, load]);

  const saveAddress = () =>
    attempt(async () => {
      const url = cleanBase(address);
      await SecureStore.setItemAsync(VPS_NAME, url);
      setBase(url);
      setAddress(url);
      await load();
      setResult({ text: 'Alamat tersimpan dan tersambung.', color: C.ok });
    });

  const saveProfiles = (list) =>
    attempt(async () => {
      const body = list.map((p) => ({ dim: p.dim, crf: Number(p.crf), mbr: Number(p.mbr) }));
      setProfiles(asText((await call(apiKey, '/api/profiles', { profiles: body })).profiles));
      setResult({ text: 'Profil tersimpan.', color: C.ok });
    });

  const change = (dim, key, value) =>
    setProfiles((list) => list.map((p) => (p.dim === dim ? { ...p, [key]: value } : p)));

  const number = (p, key) => (
    <TextInput
      value={p[key]}
      onChangeText={(v) => change(p.dim, key, v)}
      keyboardType="number-pad"
      style={[ui.input, s.number]}
    />
  );

  return (
    <View style={s.box}>
      <Text style={ui.title}>VPS</Text>
      <TextInput
        value={address}
        onChangeText={setAddress}
        autoCapitalize="none"
        autoCorrect={false}
        style={ui.input}
      />
      <Button label="Simpan alamat" onPress={saveAddress} disabled={busy} />
      {status && (
        <Text style={s.dim}>
          Mesin: {status.engine || 'tidak diketahui'} · Sisa disk {gb(status.disk_free)} dari {gb(status.disk_total)}
        </Text>
      )}
      {!!profiles.length && (
        <>
          <Text style={s.text}>Profil encode (CRF · batas kbps)</Text>
          <Text style={s.dim}>CRF makin kecil = makin tajam dan makin besar. Berlaku untuk encode berikutnya.</Text>
          {profiles.map((p) => (
            <View key={p.dim} style={s.row}>
              <Text style={[s.text, s.dimName]}>{p.dim}</Text>
              {number(p, 'crf')}
              {number(p, 'mbr')}
            </View>
          ))}
          <Button label="Simpan profil" onPress={() => saveProfiles(profiles)} disabled={busy} />
          <Button label="Kembalikan bawaan" onPress={() => saveProfiles([])} color={C.card} disabled={busy} />
        </>
      )}
      {result && <Text style={{ color: result.color }}>{result.text}</Text>}
    </View>
  );
}

const s = StyleSheet.create({
  box: { alignSelf: 'stretch', gap: 10, marginVertical: 16 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  text: { color: C.text, fontWeight: '600' },
  dim: { color: C.dim, fontSize: 12 },
  dimName: { width: 44 },
  number: { flex: 1 },
});
