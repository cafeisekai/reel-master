import { Ionicons } from '@expo/vector-icons';
import { useMemo, useState } from 'react';
import { FlatList, Modal, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';

import { previewRename, STYLES } from './rename';
import { C } from './theme';
import { Button } from './ui';

/** Banyak media: satu judul + nomor urut, sekaligus menjadi playlist. */
export default function RenameSheet({ db, ids, onSave, onClose }) {
  const [title, setTitle] = useState('');
  const [style, setStyle] = useState('part');
  const rows = useMemo(() => previewRename(db, ids, title, style), [db, ids, title, style]);
  const taken = rows.filter((r) => r.taken).length;
  const ready = !!title.trim() && !taken;

  return (
    <Modal visible animationType="slide" onRequestClose={onClose}>
      <View style={s.screen}>
        <View style={s.bar}>
          <Pressable onPress={onClose} hitSlop={12}>
            <Ionicons name="close" size={26} color={C.text} />
          </Pressable>
          <Text style={s.heading}>Ganti nama {ids.length} media</Text>
        </View>
        <View style={s.form}>
          <TextInput
            value={title}
            onChangeText={setTitle}
            placeholder="Judul playlist"
            placeholderTextColor={C.dim}
            style={s.input}
            autoFocus
          />
          <View style={s.styles}>
            {STYLES.map((x) => (
              <Pressable
                key={x.key}
                onPress={() => setStyle(x.key)}
                style={[s.chip, style === x.key && s.chipOn]}
              >
                <Text style={s.text}>Judul{x.label}</Text>
              </Pressable>
            ))}
          </View>
          {!!taken && <Text style={s.error}>{taken} nama sudah digunakan. Ganti judulnya.</Text>}
        </View>
        <FlatList
          data={rows}
          keyExtractor={(r) => r.id}
          keyboardShouldPersistTaps="handled"
          renderItem={({ item }) => (
            <View style={s.row}>
              <Text style={s.dim} numberOfLines={1}>
                {item.from}
              </Text>
              <Text style={item.taken ? s.error : s.text} numberOfLines={1}>
                {title.trim() ? `→ ${item.to}` : '→ …'}
              </Text>
            </View>
          )}
        />
        <View style={s.footer}>
          <Button
            label="Ganti nama"
            onPress={() => onSave({ title: title.trim(), style })}
            disabled={!ready}
          />
        </View>
      </View>
    </Modal>
  );
}

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: C.bg, paddingTop: 32 },
  bar: { flexDirection: 'row', alignItems: 'center', gap: 16, padding: 16 },
  heading: { color: C.text, fontSize: 20, fontWeight: '700' },
  form: { paddingHorizontal: 16, paddingBottom: 8, gap: 10 },
  input: { backgroundColor: C.input, color: C.text, borderRadius: 8, padding: 14 },
  styles: { flexDirection: 'row', gap: 8 },
  chip: { backgroundColor: C.card, borderRadius: 16, paddingHorizontal: 14, paddingVertical: 8 },
  chipOn: { backgroundColor: C.accent },
  row: { paddingHorizontal: 16, paddingVertical: 8 },
  text: { color: C.text },
  dim: { color: C.dim, fontSize: 12 },
  error: { color: C.danger },
  footer: { padding: 16, paddingBottom: 32 },
});
