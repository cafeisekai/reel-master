import { Ionicons } from '@expo/vector-icons';
import { Image } from 'expo-image';
import { useEffect, useMemo, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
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

import { change } from './actions';
import { entries, sizeText, SORTS, thumbUrl } from './catalog';
import Creators from './Creators';
import { Menu, Prompt } from './Dialogs';
import { folderTree, mediaIn } from './folders';
import LabelSheet from './LabelSheet';
import Preview from './Preview';
import RenameSheet from './RenameSheet';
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

export default function Browser({ onSettings, onLock }) {
  const { db, loading, error, refresh } = useCatalog();
  const [folderId, setFolderId] = useState('');
  const [query, setQuery] = useState('');
  const [sort, setSort] = useState('name');
  const [grid, setGrid] = useState(true);
  const [preview, setPreview] = useState(null);
  const [selected, setSelected] = useState(() => new Set());
  const [dialog, setDialog] = useState(null);
  const [working, setWorking] = useState(false);
  const [creators, setCreators] = useState(false);
  const selecting = selected.size > 0;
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
      if (selecting) setSelected(new Set());
      else if (query) setQuery('');
      else if (folderId) setFolderId(folder?.parent_id || '');
      else return false;
      return true;
    });
    return () => sub.remove();
  }, [selecting, query, folderId, folder]);

  const toggle = (id) =>
    setSelected((prev) => {
      const next = new Set(prev);
      if (!next.delete(id)) next.add(id);
      return next;
    });

  const open = (item) => {
    if (item.type === 'folder') {
      setFolderId(item.id);
      setQuery('');
    } else if (selecting) toggle(item.id);
    else setPreview(item);
  };

  // Semua perubahan lewat sini: kirim, sinkronkan, atau tampilkan alasan gagalnya.
  const run = async (path, body) => {
    setDialog(null);
    setWorking(true);
    try {
      await change(path, body);
      setSelected(new Set());
      await refresh();
    } catch (e) {
      Alert.alert('Gagal', e?.message || String(e));
    } finally {
      setWorking(false);
    }
  };

  const newFolder = () =>
    setDialog({
      type: 'prompt',
      title: 'Folder baru',
      onSubmit: (name) =>
        run('/v1/folders', { action: 'create', name, parent_id: folderId }),
    });

  // Satu media: ubah namanya saja. Banyak: judul + nomor urut jadi playlist.
  const renameMedia = () => {
    const ids = [...selected];
    if (ids.length > 1) return setDialog({ type: 'rename', ids });
    setDialog({
      type: 'prompt',
      title: 'Ganti nama',
      initial: db.media[ids[0]]?.name,
      onSubmit: (name) => run('/v1/rename', { items: [{ id: ids[0], name }] }),
    });
  };

  const deleteMedia = () => {
    const ids = [...selected];
    Alert.alert(
      `Hapus ${ids.length} media dari daftar?`,
      'Media hilang dari ReelOFF dan tidak bisa dikembalikan dari aplikasi. File di Internet Archive tetap ada.',
      [
        { text: 'Batal', style: 'cancel' },
        { text: 'Hapus', style: 'destructive', onPress: () => run('/v1/delete', { ids }) },
      ]
    );
  };

  const moveMedia = () => {
    const ids = [...selected];
    setDialog({
      type: 'menu',
      title: `Pindahkan ${ids.length} media ke`,
      options: folderTree(db).map((f) => ({
        key: f.id || 'root',
        label: f.name,
        indent: f.depth,
        onPress: () => run('/v1/move', { ids, folder_id: f.id }),
      })),
    });
  };

  const moveFolder = (item) =>
    setDialog({
      type: 'menu',
      title: `Pindahkan folder "${item.name}" ke`,
      options: folderTree(db, item.id).map((f) => ({
        key: f.id || 'root',
        label: f.name,
        indent: f.depth,
        onPress: () => run('/v1/folders', { action: 'update', id: item.id, parent_id: f.id }),
      })),
    });

  const folderMenu = (item) =>
    setDialog({
      type: 'menu',
      title: item.name,
      options: [
        {
          label: 'Pilih semua isinya',
          onPress: () => {
            setDialog(null);
            setFolderId(item.id);
            setQuery('');
            setSelected(new Set(mediaIn(db, item.id)));
          },
        },
        {
          label: 'Ganti nama',
          onPress: () =>
            setDialog({
              type: 'prompt',
              title: 'Ganti nama folder',
              initial: item.name,
              onSubmit: (name) => run('/v1/folders', { action: 'update', id: item.id, name }),
            }),
        },
        { label: 'Pindahkan folder', onPress: () => moveFolder(item) },
        {
          label: 'Hapus folder (harus kosong)',
          danger: true,
          onPress: () => {
            setDialog(null);
            Alert.alert('Hapus folder?', item.name, [
              { text: 'Batal', style: 'cancel' },
              {
                text: 'Hapus',
                style: 'destructive',
                onPress: () => run('/v1/folders', { action: 'delete', id: item.id }),
              },
            ]);
          },
        },
      ],
    });

  const hold = (item) => (item.type === 'folder' ? folderMenu(item) : toggle(item.id));
  const selectAll = () =>
    setSelected(new Set(data.filter((e) => e.type === 'media').map((e) => e.id)));

  const nextSort = () => setSort(SORTS[(SORTS.findIndex((x) => x.key === sort) + 1) % 3].key);

  const render = ({ item }) =>
    grid ? (
      <Pressable
        onPress={() => open(item)}
        onLongPress={() => hold(item)}
        style={{ width: size, padding: 4 }}
      >
        <Thumb db={db} item={item} style={[s.tile, { height: size - 8 }]} />
        {selected.has(item.id) && <Ionicons name="checkmark-circle" size={24} style={s.check} />}
        <Text numberOfLines={1} style={s.tileName}>
          {item.name}
        </Text>
      </Pressable>
    ) : (
      <Pressable
        onPress={() => open(item)}
        onLongPress={() => hold(item)}
        style={[s.row, selected.has(item.id) && s.picked]}
      >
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
      {selecting ? (
        <View style={s.bar}>
          <Icon name="close" onPress={() => setSelected(new Set())} />
          <Text style={s.title}>{selected.size} dipilih</Text>
          <Icon name="checkmark-done" onPress={selectAll} />
          <Icon name="pencil" onPress={renameMedia} />
          <Icon name="pricetag" onPress={() => setDialog({ type: 'label', ids: [...selected] })} />
          <Icon name="arrow-redo" onPress={moveMedia} />
          <Icon name="trash" onPress={deleteMedia} />
        </View>
      ) : (
        <View style={s.bar}>
          {!!folderId && (
            <Icon name="arrow-back" onPress={() => setFolderId(folder?.parent_id || '')} />
          )}
          <Text numberOfLines={1} style={s.title}>
            {folder?.name || 'File'}
          </Text>
          <Icon name="people" onPress={() => setCreators(true)} />
          <Icon name="add-circle" onPress={newFolder} />
          <Icon name={grid ? 'list' : 'grid'} onPress={() => setGrid(!grid)} />
          <Icon name="refresh" onPress={refresh} />
          <Icon name="settings-sharp" onPress={onSettings} />
        </View>
      )}
      {working && <ActivityIndicator color={C.accent} />}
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
        extraData={selected}
        keyExtractor={(item) => item.key}
        renderItem={render}
        contentContainerStyle={s.content}
        refreshControl={<RefreshControl refreshing={loading} onRefresh={refresh} />}
        ListEmptyComponent={
          <Text style={s.empty}>{loading ? 'Memuat…' : query ? 'Tidak ditemukan' : 'Kosong'}</Text>
        }
      />
      {dialog?.type === 'menu' && (
        <Menu title={dialog.title} options={dialog.options} onClose={() => setDialog(null)} />
      )}
      {dialog?.type === 'prompt' && (
        <Prompt
          title={dialog.title}
          initial={dialog.initial}
          onSubmit={dialog.onSubmit}
          onClose={() => setDialog(null)}
        />
      )}
      {dialog?.type === 'label' && (
        <LabelSheet
          db={db}
          ids={dialog.ids}
          onSave={(changes) => run('/v1/label', { ids: dialog.ids, ...changes })}
          onClose={() => setDialog(null)}
        />
      )}
      {dialog?.type === 'rename' && (
        <RenameSheet
          db={db}
          ids={dialog.ids}
          onSave={(playlist) => run('/v1/rename', { ids: dialog.ids, playlist })}
          onClose={() => setDialog(null)}
        />
      )}
      {preview && <Preview db={db} item={preview} onClose={() => setPreview(null)} />}
      {creators && (
        <Creators
          db={db}
          loading={loading}
          error={error}
          refresh={refresh}
          onLock={onLock}
          onClose={() => setCreators(false)}
        />
      )}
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
  check: { position: 'absolute', top: 8, right: 8, color: C.accent },
  picked: { backgroundColor: C.card, borderRadius: 8 },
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
