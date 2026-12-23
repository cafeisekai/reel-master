import * as LocalAuthentication from 'expo-local-authentication';
import * as SecureStore from 'expo-secure-store';
import { StatusBar } from 'expo-status-bar';
import { useCallback, useEffect, useRef, useState } from 'react';
import {
  ActivityIndicator,
  AppState,
  KeyboardAvoidingView,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import { checkKey } from './src/api';
import { C } from './src/theme';

const KEY_NAME = 'reeloff_admin_key';

function Button({ label, onPress, color = C.accent, disabled }) {
  return (
    <Pressable
      onPress={onPress}
      disabled={disabled}
      style={[s.button, { backgroundColor: color, opacity: disabled ? 0.5 : 1 }]}
    >
      <Text style={s.buttonText}>{label}</Text>
    </Pressable>
  );
}

function Lock({ onOpen }) {
  const [message, setMessage] = useState('');
  const pending = useRef(false);
  const run = useRef(0);

  const unlock = useCallback(async () => {
    const mine = ++run.current;
    setMessage('');
    try {
      // Permintaan lama yang menggantung dibatalkan dulu, supaya tombol selalu berfungsi.
      if (pending.current) await LocalAuthentication.cancelAuthenticate();
      pending.current = true;
      const level = await LocalAuthentication.getEnrolledLevelAsync();
      if (mine !== run.current) return;
      if (level === LocalAuthentication.SecurityLevel.NONE) {
        setMessage('Pasang dulu sidik jari atau kunci layar di pengaturan HP.');
        return;
      }
      const result = await LocalAuthentication.authenticateAsync({
        promptMessage: 'Buka ReelOFF Admin',
      });
      if (mine !== run.current) return;
      if (result.success) onOpen();
      else setMessage('Belum terbuka. Coba lagi.');
    } catch (e) {
      if (mine === run.current) setMessage(e?.message || String(e));
    } finally {
      if (mine === run.current) pending.current = false;
    }
  }, [onOpen]);

  // Pop-up sidik jari hanya bisa muncul saat aplikasi ada di depan. Layar ini juga dipasang
  // saat aplikasi pergi ke belakang, jadi tunggu sampai aktif lagi.
  useEffect(() => {
    let asked = false;
    const ask = (state) => {
      if (state !== 'active' || asked) return;
      asked = true;
      unlock();
    };
    ask(AppState.currentState);
    const sub = AppState.addEventListener('change', ask);
    return () => sub.remove();
  }, [unlock]);

  return (
    <View style={s.center}>
      <Text style={s.title}>ReelOFF Admin</Text>
      {!!message && <Text style={s.dim}>{message}</Text>}
      <Button label="Buka dengan sidik jari" onPress={unlock} />
    </View>
  );
}

function KeyScreen() {
  const [saved, setSaved] = useState(undefined);
  const [text, setText] = useState('');
  const [status, setStatus] = useState(null);
  const [busy, setBusy] = useState(false);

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
      {busy && <ActivityIndicator color={C.accent} />}
      {status && <Text style={[s.dim, { color: status.color }]}>{status.text}</Text>}
    </KeyboardAvoidingView>
  );
}

export default function App() {
  const [open, setOpen] = useState(false);

  // Keluar dari aplikasi = terkunci lagi.
  useEffect(() => {
    const sub = AppState.addEventListener('change', (state) => {
      if (state === 'background') setOpen(false);
    });
    return () => sub.remove();
  }, []);

  const onOpen = useCallback(() => setOpen(true), []);

  return (
    <SafeAreaProvider>
      <StatusBar style="light" />
      <SafeAreaView style={s.screen}>{open ? <KeyScreen /> : <Lock onOpen={onOpen} />}</SafeAreaView>
    </SafeAreaProvider>
  );
}

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: C.bg },
  center: { flex: 1, justifyContent: 'center', padding: 24, gap: 14 },
  title: { color: C.text, fontSize: 22, fontWeight: '700', textAlign: 'center' },
  dim: { color: C.dim, textAlign: 'center' },
  input: { backgroundColor: C.input, color: C.text, borderRadius: 8, padding: 14 },
  button: { borderRadius: 8, padding: 14, alignItems: 'center' },
  buttonText: { color: C.text, fontWeight: '600' },
});
