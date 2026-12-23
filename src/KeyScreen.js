import * as SecureStore from 'expo-secure-store';
import { useEffect, useState } from 'react';
import {
  ActivityIndicator,
  BackHandler,
  KeyboardAvoidingView,
  Text,
  TextInput,
} from 'react-native';

import { checkKey } from './api';
import { C } from './theme';
import { Button, s } from './ui';

const KEY_NAME = 'reeloff_admin_key';

export default function KeyScreen({ onBack }) {
  const [saved, setSaved] = useState(undefined);
  const [text, setText] = useState('');
  const [status, setStatus] = useState(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      onBack();
      return true;
    });
    return () => sub.remove();
  }, [onBack]);

  useEffect(() => {
    SecureStore.getItemAsync(KEY_NAME)
      .then(setSaved)
      .catch(() => setSaved(null));
  }, []);

  const test = async (key, store) => {
    setBusy(true);
    setStatus(null);
    try {
      if (!(await checkKey(key))) {
        setStatus({ text: 'Kunci salah.', color: C.danger });
        return;
      }
      if (store) {
        await SecureStore.setItemAsync(KEY_NAME, key);
        setSaved(key);
        setText('');
      }
      setStatus({ text: 'Tersambung. Kunci benar.', color: C.ok });
    } catch (e) {
      setStatus({ text: e?.message || String(e), color: C.danger });
    } finally {
      setBusy(false);
    }
  };

  const forget = async () => {
    await SecureStore.deleteItemAsync(KEY_NAME);
    setSaved(null);
    setStatus(null);
  };

  if (saved === undefined) return <ActivityIndicator style={s.center} color={C.accent} />;

  return (
    <KeyboardAvoidingView behavior="padding" style={s.center}>
      <Text style={s.title}>Kunci Admin</Text>
      {saved ? (
        <>
          <Text style={s.dim}>Tersimpan, berakhiran {saved.slice(-4)}</Text>
          <Button label="Cek sambungan" onPress={() => test(saved, false)} disabled={busy} />
          <Button label="Hapus kunci" onPress={forget} color={C.card} disabled={busy} />
        </>
      ) : (
        <>
          <TextInput
            value={text}
            onChangeText={setText}
            placeholder="Tempel kunci Admin"
            placeholderTextColor={C.dim}
            secureTextEntry
            autoCapitalize="none"
            autoCorrect={false}
            style={s.input}
          />
          <Button
            label="Simpan"
            onPress={() => test(text.trim(), true)}
            disabled={busy || !text.trim()}
          />
        </>
      )}
      <Button label="Kembali" onPress={onBack} color={C.card} />
      {busy && <ActivityIndicator color={C.accent} />}
      {status && <Text style={[s.dim, { color: status.color }]}>{status.text}</Text>}
    </KeyboardAvoidingView>
  );
}
