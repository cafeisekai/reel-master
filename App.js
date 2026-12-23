import { Ionicons } from '@expo/vector-icons';
import { useFonts } from 'expo-font';
import { StatusBar } from 'expo-status-bar';
import { useCallback, useEffect, useState } from 'react';
import { AppState } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import Browser from './src/Browser';
import KeyScreen from './src/KeyScreen';
import { Lock } from './src/Lock';
import { s } from './src/ui';

export default function App() {
  const [open, setOpen] = useState(false);
  const [screen, setScreen] = useState('files');
  const [fontsLoaded] = useFonts(Ionicons.font);

  // Keluar dari aplikasi = terkunci lagi.
  useEffect(() => {
    const sub = AppState.addEventListener('change', (state) => {
      if (state === 'background') setOpen(false);
    });
    return () => sub.remove();
  }, []);

  const onOpen = useCallback(() => setOpen(true), []);
  const back = useCallback(() => setScreen('files'), []);
  const settings = useCallback(() => setScreen('key'), []);

  if (!fontsLoaded) return null;

  let body = <Lock onOpen={onOpen} />;
  if (open) {
    body = screen === 'key' ? <KeyScreen onBack={back} /> : <Browser onSettings={settings} />;
  }

  return (
    <SafeAreaProvider>
      <StatusBar style="light" />
      <SafeAreaView style={s.screen}>{body}</SafeAreaView>
    </SafeAreaProvider>
  );
}
