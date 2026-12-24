import { Ionicons } from '@expo/vector-icons';
import { useEffect, useState } from 'react';
import {
  ActivityIndicator,
  Image,
  Modal,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';

import { Menu } from './Dialogs';
import { folderTree } from './folders';
import { C } from './theme';
import { Button, s as ui } from './ui';
import { useCatalog } from './useCatalog';
import { call, LABEL_FIELDS, labelsFrom } from './vps';

const DIMS = ['2D', '3D', 'Real'];
const message = (e) => e?.message || String(e);

function Chip({ label, on, onPress }) {
  return (
    <Pressable onPress={onPress} style={[s.chip, on && s.chipOn]}>
      <Text style={s.text}>{label}</Text>
    </Pressable>
  );
}

function Field(props) {
  return (
    <TextInput
      placeholderTextColor={C.dim}
      autoCorrect={false}
      {...props}
      style={ui.input}
    />
  );
}

/** Formulir satu job: ID batch, folder, jenis, nama, label, subtitle. */
export default function FormSheet({ apiKey, id, onClose }) {
  const { db } = useCatalog();
  const [info, setInfo] = useState(null);
  const [batch, setBatch] = useState('');
  const [batchState, setBatchState] = useState(null);
  const [folderId, setFolderId] = useState('');
  const [picking, setPicking] = useState(false);
  const [dim, setDim] = useState('');
  const [base, setBase] = useState('');
  const [preview, setPreview] = useState(null);
  const [labels, setLabels] = useState({});
  const [subs, setSubs] = useState({});
  const [frames, setFrames] = useState({});
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    call(apiKey, `/api/jobs/${id}/form`)
      .then((data) => {
        setInfo(data);
        setBatch(data.batch);
      })
      .catch((e) => setError(message(e)));
  }, [apiKey, id]);

  // Cek ID ke Internet Archive setelah berhenti mengetik.
  useEffect(() => {
    setBatchState(null);
    const value = batch.trim();
    if (!value) return undefined;
    let stale = false;
    const timer = setTimeout(async () => {
      try {
        const r = await call(apiKey, `/api/batch/${encodeURIComponent(value)}`);
        if (!stale) setBatchState(r);
      } catch (e) {
        if (!stale) setBatchState({ ok: false, error: message(e) });
      }
    }, 700);
    return () => {
      stale = true;
      clearTimeout(timer);
    };
  }, [apiKey, batch]);

  useEffect(() => {
    setPreview(null);
    let stale = false;
    const timer = setTimeout(async () => {
      try {
        const r = await call(apiKey, `/api/jobs/${id}/names`, { base });
        if (!stale) setPreview(r);
      } catch (e) {
        if (!stale) setError(message(e));
      }
    }, 700);
    return () => {
      stale = true;
      clearTimeout(timer);
    };
  }, [apiKey, id, base]);

  const sample = async (path) => {
    setFrames((f) => ({ ...f, [path]: { loading: true } }));
    try {
      const r = await call(apiKey, `/api/jobs/${id}/frame`, {
        path,
        dim: dim || '2D',
        track: subs[path] ?? null,
      });
      setFrames((f) => ({ ...f, [path]: r }));
    } catch (e) {
      setFrames((f) => ({ ...f, [path]: { error: message(e) } }));
    }
  };

  const pickTrack = (path, track) => {
    setSubs((prev) => {
      const next = { ...prev };
      if (track === null) delete next[path];
      else next[path] = track;
      return next;
    });
    setFrames((f) => ({ ...f, [path]: undefined }));
  };

  const save = async () => {
    setBusy(true);
    setError('');
    try {
      await call(apiKey, `/api/jobs/${id}/form`, {
        batch: batch.trim(),
        folder_id: folderId,
        dim,
        base,
        labels: labelsFrom(labels),
        subs,
      });
      onClose();
    } catch (e) {
      setError(message(e));
      setBusy(false);
    }
  };

  const tree = db ? folderTree(db) : [];
  const folderName = folderId ? db?.folders[folderId]?.name : 'File (paling atas)';
  const videos = info?.files.filter((f) => f.kind === 'video') || [];
  const ready = !!info && !!batchState?.ok && !!dim && !!preview && !preview.clash.length;

  return (
    <Modal visible animationType="slide" onRequestClose={onClose}>
      <View style={s.screen}>
        <View style={s.bar}>
          <Pressable onPress={onClose} hitSlop={12}>
            <Ionicons name="close" size={26} color={C.text} />
          </Pressable>
          <Text style={s.heading}>Formulir job #{id}</Text>
        </View>
        {!info ? (
          <View style={ui.center}>
            {error ? <Text style={s.error}>{error}</Text> : <ActivityIndicator color={C.accent} />}
          </View>
        ) : (
          <ScrollView contentContainerStyle={s.form} keyboardShouldPersistTaps="handled">
            <Text style={s.label}>ID batch</Text>
            <Field value={batch} onChangeText={setBatch} autoCapitalize="none" />
            {!!batch.trim() && (
              <Text style={batchState ? (batchState.ok ? s.ok : s.error) : s.dim}>
                {batchState ? (batchState.ok ? 'ID bisa dipakai' : batchState.error) : 'Mengecek…'}
              </Text>
            )}

            <Text style={s.label}>Folder</Text>
            <Button label={folderName || '…'} color={C.card} onPress={() => setPicking(true)} />

            <Text style={s.label}>Jenis</Text>
            <View style={s.chips}>
              {DIMS.map((x) => (
                <Chip key={x} label={x} on={dim === x} onPress={() => setDim(x)} />
              ))}
            </View>

            <Text style={s.label}>Nama dasar (kosong = nama asli)</Text>
            <Field value={base} onChangeText={setBase} />
            {!preview && <Text style={s.dim}>Menyiapkan pratinjau nama…</Text>}
            {preview?.files.map((f) => (
              <View key={f.path}>
                <Text style={s.dim} numberOfLines={1}>
                  {f.path}
                </Text>
                <Text style={preview.clash.includes(f.name) ? s.error : s.text} numberOfLines={1}>
                  → {f.name}
                </Text>
              </View>
            ))}
            {!!preview?.clash.length && <Text style={s.error}>Ada nama yang sudah digunakan.</Text>}

            <Text style={s.label}>Label (pisahkan dengan koma, boleh kosong)</Text>
            {LABEL_FIELDS.map((x) => (
              <Field
                key={x.type}
                placeholder={x.label}
                value={labels[x.type] || ''}
                onChangeText={(v) => setLabels((l) => ({ ...l, [x.type]: v }))}
              />
            ))}

            {!!videos.length && <Text style={s.label}>Video dan subtitle</Text>}
            {videos.map((v) => (
              <View key={v.path} style={s.card}>
                <Text style={s.text} numberOfLines={1}>
                  {v.path}
                </Text>
                {v.subs.length ? (
                  <View style={s.chips}>
                    <Chip
                      label="Otomatis"
                      on={subs[v.path] === undefined}
                      onPress={() => pickTrack(v.path, null)}
                    />
                    {v.subs.map((t, n) => (
                      <Chip
                        key={n}
                        label={`${n}: ${t}`}
                        on={subs[v.path] === n}
                        onPress={() => pickTrack(v.path, n)}
                      />
                    ))}
                  </View>
                ) : (
                  <Text style={s.dim}>Tanpa subtitle</Text>
                )}
                <Button
                  label={frames[v.path]?.loading ? 'Membuat contoh…' : 'Lihat contoh frame'}
                  color={C.input}
                  disabled={frames[v.path]?.loading}
                  onPress={() => sample(v.path)}
                />
                {!!frames[v.path]?.image && (
                  <Image source={{ uri: frames[v.path].image }} style={s.frame} resizeMode="contain" />
                )}
                {!!frames[v.path]?.missing_fonts?.length && (
                  <Text style={s.error}>
                    Font tidak ada, diganti Noto: {frames[v.path].missing_fonts.join(', ')}
                  </Text>
                )}
                {!!frames[v.path]?.error && <Text style={s.error}>{frames[v.path].error}</Text>}
              </View>
            ))}

            {!!error && <Text style={s.error}>{error}</Text>}
            <Button label={busy ? 'Menyimpan…' : 'Mulai olah'} onPress={save} disabled={busy || !ready} />
          </ScrollView>
        )}
        {picking && (
          <Menu
            title="Simpan ke folder"
            options={tree.map((f) => ({
              key: f.id || 'root',
              label: f.name,
              indent: f.depth,
              onPress: () => {
                setFolderId(f.id);
                setPicking(false);
              },
            }))}
            onClose={() => setPicking(false)}
          />
        )}
      </View>
    </Modal>
  );
}

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: C.bg, paddingTop: 32 },
  bar: { flexDirection: 'row', alignItems: 'center', gap: 16, padding: 16 },
  heading: { color: C.text, fontSize: 20, fontWeight: '700' },
  form: { paddingHorizontal: 16, paddingBottom: 48, gap: 10 },
  label: { color: C.text, fontWeight: '700', marginTop: 8 },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  chip: { backgroundColor: C.input, borderRadius: 16, paddingHorizontal: 14, paddingVertical: 8 },
  chipOn: { backgroundColor: C.accent },
  card: { backgroundColor: C.card, borderRadius: 8, padding: 12, gap: 8 },
  frame: { width: '100%', aspectRatio: 16 / 9, backgroundColor: '#000' },
  text: { color: C.text },
  dim: { color: C.dim, fontSize: 12 },
  ok: { color: C.ok },
  error: { color: C.danger },
});
