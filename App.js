import { Ionicons } from '@expo/vector-icons';
import { useFonts } from 'expo-font';
import { StatusBar } from 'expo-status-bar';
import { useCallback, useEffect, useState } from 'react';
import { AppState, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import Browser from './src/Browser';
import { isHeld } from './src/keepOpen';
import KeyScreen from './src/KeyScreen';
import { Lock } from './src/Lock';
import Remoter from './src/Remoter';
import { C } from './src/theme';
import { s } from './src/ui';

const TABS = [
  { key: 'files', label: 'File', icon: 'folder' },
  { key: 'remoter', label: 'Remoter', icon: 'cloud-download' },
];

export default function App() {
  const [open, setOpen] = useState(false);
  const [tab, setTab] = useState('files');
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [fontsLoaded] = useFonts(Ionicons.font);

  // Keluar dari aplikasi = terkunci lagi, kecuali sedang membuka pemilih gambar.
  useEffect(() => {
    const sub = AppState.addEventListener('change', (state) => {
      if (state === 'background' && !isHeld()) setOpen(false);
    });
    return () => sub.remove();
  }, []);

  const onOpen = useCallback(() => setOpen(true), []);
  const back = useCallback(() => setSettingsOpen(false), []);
  const settings = useCallback(() => setSettingsOpen(true), []);
  const lock = useCallback(() => setOpen(false), []);

  if (!fontsLoaded) return null;

  let body = <Lock onOpen={onOpen} />;
  if (open && settingsOpen) body = <KeyScreen onBack={back} />;
  else if (open) {
    body = (
      <>
        <View style={t.fill}>
          {tab === 'files' ? (
            <Browser onSettings={settings} onLock={lock} />
          ) : (
            <Remoter onSettings={settings} />
          )}
        </View>
        <View style={t.tabs}>
          {TABS.map((x) => {
            const color = x.key === tab ? C.accent : C.dim;
            return (
              <Pressable key={x.key} onPress={() => setTab(x.key)} style={t.tab}>
                <Ionicons name={x.icon} size={22} color={color} />
                <Text style={[t.label, { color }]}>{x.label}</Text>
              </Pressable>
            );
          })}
        </View>
      </>
    );
  }

  return (
    <SafeAreaProvider>
      <StatusBar style="light" />
      <SafeAreaView style={s.screen}>{body}</SafeAreaView>
    </SafeAreaProvider>
  );
}

const t = StyleSheet.create({
  fill: { flex: 1 },
  tabs: { flexDirection: 'row', backgroundColor: C.card },
  tab: { flex: 1, alignItems: 'center', paddingVertical: 8, gap: 2 },
  label: { fontSize: 12 },
});
