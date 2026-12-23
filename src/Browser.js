import { Ionicons } from '@expo/vector-icons';
import { Image } from 'expo-image';
import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  BackHandler,
  FlatList,
  Pressable,
  RefreshControl,
  StyleSheet,
  Text,
  TextInput,
  useWindowDimensions,
  View,
} from 'react-native';

import { entries, sizeText, SORTS, thumbUrl } from './catalog';
import Preview from './Preview';
import { C } from './theme';
import { useCatalog } from './useCatalog';

function Icon({ name, onPress }) {
  return (
    <Pressable onPress={onPress} hitSlop={10} style={s.icon}>
      <Ionicons name={name} size={22} color={C.text} />
    </Pressable>
  );
}

function Thumb({ db, item, style }) {
  if (item.type === 'folder') {
    return (
      <View style={[style, s.blank]}>
        <Ionicons name="folder" size={28} color={C.accent} />
      </View>
    );
  }
  return (
    <View style={style}>
      <Image source={thumbUrl(db, item)} style={StyleSheet.absoluteFill} contentFit="cover" />
      {item.kind === 'video' && (
        <Ionicons name="play-circle" size={20} color={C.text} style={s.play} />
      )}
    </View>
  );
}

export default function Browser({ onSettings }) {
  const { db, loading, error, refresh } = useCatalog();
  const [folderId, setFolderId] = useState('');
  const [query, setQuery] = useState('');
  const [sort, setSort] = useState('name');
  const [grid, setGrid] = useState(true);
  const [preview, setPreview] = useState(null);
  const { width } = useWindowDimensions();
  const size = Math.floor((width - 16) / 3);

  const folder = db?.folders[folderId];
  const data = useMemo(
    () => (db ? entries(db, folderId, { query, sort }) : []),
    [db, folderId, query, sort]
  );

  // Tombol kembali HP: hapus pencarian dulu, lalu naik satu folder.
  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      if (query) setQuery('');
      else if (folderId) setFolderId(folder?.parent_id || '');
      else return false;
      return true;
    });
    return () => sub.remove();
  }, [query, folderId, folder]);

  const open = useCallback((item) => {
    if (item.type === 'folder') {
      setFolderId(item.id);
      setQuery('');
    } else setPreview(item);
  }, []);

  const nextSort = () => setSort(SORTS[(SORTS.findIndex((x) => x.key === sort) + 1) % 3].key);

  const render = ({ item }) =>
    grid ? (
      <Pressable onPress={() => open(item)} style={{ width: size, padding: 4 }}>
        <Thumb db={db} item={item} style={[s.tile, { height: size - 8 }]} />
        <Text numberOfLines={1} style={s.tileName}>
          {item.name}
        </Text>
      </Pressable>
    ) : (
      <Pressable onPress={() => open(item)} style={s.row}>
        <Thumb db={db} item={item} style={s.rowThumb} />
        <View style={s.fill}>
          <Text numberOfLines={1} style={s.text}>
            {item.name}
          </Text>
          {item.type === 'media' && (
            <Text style={s.dim}>{`${item.dim} · ${sizeText(item.size)}`}</Text>
          )}
        </View>
      </Pressable>
    );

  return (
    <View style={s.fill}>
      <View style={s.bar}>
        {!!folderId && (
          <Icon name="arrow-back" onPress={() => setFolderId(folder?.parent_id || '')} />
        )}
        <Text numberOfLines={1} style={s.title}>
          {folder?.name || 'File'}
        </Text>
        <Icon name={grid ? 'list' : 'grid'} onPress={() => setGrid(!grid)} />
        <Icon name="refresh" onPress={refresh} />
        <Icon name="settings-sharp" onPress={onSettings} />
      </View>
      <View style={s.tools}>
        <TextInput
          value={query}
          onChangeText={setQuery}
          placeholder="Cari nama atau label"
          placeholderTextColor={C.dim}
          style={s.search}
        />
        <Pressable onPress={nextSort} style={s.sort}>
          <Ionicons name="swap-vertical" size={16} color={C.text} />
          <Text style={s.text}>{SORTS.find((x) => x.key === sort).label}</Text>
        </Pressable>
      </View>
      {!!error && <Text style={s.error}>{error}</Text>}
      <FlatList
        key={grid ? 'grid' : 'list'}
        numColumns={grid ? 3 : 1}
        data={data}
        keyExtractor={(item) => item.key}
        renderItem={render}
        contentContainerStyle={s.content}
        refreshControl={<RefreshControl refreshing={loading} onRefresh={refresh} />}
        ListEmptyComponent={
          <Text style={s.empty}>{loading ? 'Memuat…' : query ? 'Tidak ditemukan' : 'Kosong'}</Text>
        }
      />
      {preview && <Preview db={db} item={preview} onClose={() => setPreview(null)} />}
    </View>
  );
}

const s = StyleSheet.create({
  fill: { flex: 1 },
  bar: { flexDirection: 'row', alignItems: 'center', gap: 16, paddingHorizontal: 16, height: 52 },
  title: { flex: 1, color: C.text, fontSize: 20, fontWeight: '700' },
  icon: { padding: 2 },
  tools: { flexDirection: 'row', gap: 8, paddingHorizontal: 12, paddingBottom: 8 },
  search: {
    flex: 1,
    backgroundColor: C.input,
    color: C.text,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 8,
  },
  sort: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    backgroundColor: C.card,
    borderRadius: 8,
    paddingHorizontal: 12,
  },
  content: { paddingHorizontal: 8, paddingBottom: 24 },
  tile: { borderRadius: 8, overflow: 'hidden', backgroundColor: C.card },
  tileName: { color: C.dim, fontSize: 12, marginTop: 4 },
  blank: { alignItems: 'center', justifyContent: 'center' },
  play: { position: 'absolute', right: 6, bottom: 6 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 8 },
  rowThumb: {
    width: 52,
    height: 52,
    borderRadius: 8,
    overflow: 'hidden',
    backgroundColor: C.card,
  },
  text: { color: C.text },
  dim: { color: C.dim, fontSize: 12, marginTop: 2 },
  empty: { color: C.dim, textAlign: 'center', marginTop: 48 },
  error: { color: C.danger, paddingHorizontal: 16, paddingBottom: 8 },
});
