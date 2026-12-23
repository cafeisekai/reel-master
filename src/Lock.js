import * as LocalAuthentication from 'expo-local-authentication';
import { useCallback, useEffect, useRef, useState } from 'react';
import { AppState, Text, View } from 'react-native';

import { Button, s } from './ui';

export function Lock({ onOpen }) {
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
