import { Ionicons } from '@expo/vector-icons';
import { Image } from 'expo-image';
import { useMemo, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  FlatList,
  Modal,
  Pressable,
  RefreshControl,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';

import { change } from './actions';
import { avatarUrl } from './api';
import { creatorRows } from './avatar';
import { pickAvatar } from './pickAvatar';
import { C } from './theme';
import { Button, s as ui } from './ui';

const message = (e) => e?.message || String(e);

function Photo({ uri, size }) {
  const round = { width: size, height: size, borderRadius: size / 2 };
  return (
    <View style={[s.photo, round]}>
      {uri ? (
        <Image source={uri} style={StyleSheet.absoluteFill} contentFit="cover" />
      ) : (
        <Ionicons name="person" size={size / 2} color={C.dim} />
      )}
    </View>
  );
}

/** Foto kreator: ketuk untuk memilih, tahan untuk menghapus. */
export default function Creators({ db, loading, error, refresh, onLock, onClose }) {
  const [query, setQuery] = useState('');
  const [draft, setDraft] = useState(null); // { id, name, base64 }
  const [busy, setBusy] = useState(false);
  const data = useMemo(() => (db ? creatorRows(db, query) : []), [db, query]);

  const choose = async ({ id, name }) => {
    if (busy) return;
    setBusy(true);
    try {
      const base64 = await pickAvatar(onLock);
      if (base64) setDraft({ id, name, base64 });
    } catch (e) {
      Alert.alert('Gagal', message(e));
    } finally {
      setBusy(false);
    }
  };

  const send = async (id, base64) => {
    setBusy(true);
    try {
      await change('/v1/avatar', { label_id: id, data: base64 });
      setDraft(null);
      await refresh();
    } catch (e) {
      Alert.alert('Gagal', message(e));
    } finally {
      setBusy(false);
    }
  };

  const remove = (item) => {
    if (busy || !item.avatar) return;
    Alert.alert('Hapus foto?', item.name, [
      { text: 'Batal', style: 'cancel' },
      { text: 'Hapus', style: 'destructive', onPress: () => send(item.id, null) },
    ]);
  };

  const back = () => {
    if (!draft) onClose();
    else if (!busy) setDraft(null);
  };

  return (
    <Modal visible animationType="slide" onRequestClose={back}>
      <SafeAreaProvider>
        <SafeAreaView style={ui.screen}>
          <View style={s.bar}>
            <Pressable onPress={back} hitSlop={12}>
              <Ionicons name="arrow-back" size={24} color={C.text} />
            </Pressable>
            <Text style={s.title}>Kreator</Text>
          </View>
          {busy && <ActivityIndicator color={C.accent} />}
          {draft ? (
            <View style={ui.center}>
              <View style={s.middle}>
                <Photo uri={`data:image/jpeg;base64,${draft.base64}`} size={192} />
              </View>
              <Text style={ui.title}>{draft.name}</Text>
              <Button label="Simpan" onPress={() => send(draft.id, draft.base64)} disabled={busy} />
              <Button label="Pilih lagi" color={C.card} onPress={() => choose(draft)} disabled={busy} />
              <Button label="Batal" color={C.card} onPress={() => setDraft(null)} disabled={busy} />
            </View>
          ) : (
            <>
              <TextInput
                value={query}
                onChangeText={setQuery}
                placeholder="Cari kreator"
                placeholderTextColor={C.dim}
                style={[ui.input, s.search]}
              />
              <Text style={s.hint}>Ketuk untuk memilih foto, tahan untuk menghapusnya.</Text>
              {!!error && <Text style={s.error}>{error}</Text>}
              <FlatList
                data={data}
                keyExtractor={(item) => String(item.id)}
                keyboardShouldPersistTaps="handled"
                contentContainerStyle={s.content}
                refreshControl={<RefreshControl refreshing={loading} onRefresh={refresh} />}
                ListEmptyComponent={
                  <Text style={s.empty}>
                    {loading ? 'Memuat…' : query ? 'Tidak ditemukan' : 'Belum ada kreator'}
                  </Text>
                }
                renderItem={({ item }) => (
                  <Pressable onPress={() => choose(item)} onLongPress={() => remove(item)} style={s.row}>
                    <Photo uri={item.avatar && avatarUrl(item.id, item.avatar)} size={48} />
                    <View style={s.fill}>
                      <Text numberOfLines={1} style={s.text}>
                        {item.name}
                      </Text>
                      <Text style={s.dim}>{item.count} media</Text>
                    </View>
                  </Pressable>
                )}
              />
            </>
          )}
        </SafeAreaView>
      </SafeAreaProvider>
    </Modal>
  );
}

const s = StyleSheet.create({
  fill: { flex: 1 },
  bar: { flexDirection: 'row', alignItems: 'center', gap: 16, paddingHorizontal: 16, height: 52 },
  title: { color: C.text, fontSize: 20, fontWeight: '700' },
  search: { marginHorizontal: 12 },
  hint: { color: C.dim, fontSize: 12, paddingHorizontal: 16, paddingVertical: 8 },
  content: { paddingHorizontal: 8, paddingBottom: 24 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 8 },
  photo: { backgroundColor: C.card, overflow: 'hidden', alignItems: 'center', justifyContent: 'center' },
  middle: { alignItems: 'center' },
  text: { color: C.text },
  dim: { color: C.dim, fontSize: 12, marginTop: 2 },
  empty: { color: C.dim, textAlign: 'center', marginTop: 48 },
  error: { color: C.danger, paddingHorizontal: 16, paddingBottom: 8 },
});
