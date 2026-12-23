import { Ionicons } from '@expo/vector-icons';
import { useState } from 'react';
import { Modal, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';

import { GROUPS, labelChanges, labelKey, labelRows, nextState } from './labels';
import { C } from './theme';
import { Button } from './ui';

const ICON = { all: 'checkbox', some: 'remove-circle', none: 'square-outline' };

export default function LabelSheet({ db, ids, onSave, onClose }) {
  const [rows, setRows] = useState(() => labelRows(db, ids));
  const [picked, setPicked] = useState({});
  const [drafts, setDrafts] = useState({});
  const changes = labelChanges(rows, picked);
  const count = changes.add.length + changes.remove.length;

  const addNew = (type) => {
    const name = (drafts[type] || '').trim();
    if (!name) return;
    const key = labelKey(type, name);
    if (!rows.some((r) => r.key === key)) {
      setRows([...rows, { key, type, name, state: 'none' }]);
    }
    setPicked({ ...picked, [key]: 'all' });
    setDrafts({ ...drafts, [type]: '' });
  };

  return (
    <Modal visible animationType="slide" onRequestClose={onClose}>
      <View style={s.screen}>
        <View style={s.bar}>
          <Pressable onPress={onClose} hitSlop={12}>
            <Ionicons name="close" size={26} color={C.text} />
          </Pressable>
          <Text style={s.title}>Label {ids.length} media</Text>
        </View>
        <ScrollView contentContainerStyle={s.body} keyboardShouldPersistTaps="handled">
          {GROUPS.map((g) => (
            <View key={g.type}>
              <Text style={s.group}>{g.title}</Text>
              <View style={s.chips}>
                {rows
                  .filter((r) => r.type === g.type)
                  .map((r) => {
                    const state = picked[r.key] ?? r.state;
                    return (
                      <Pressable
                        key={r.key}
                        onPress={() =>
                          setPicked({ ...picked, [r.key]: nextState(state, r.state) })
                        }
                        style={[s.chip, state === 'all' && s.chipOn]}
                      >
                        <Ionicons name={ICON[state]} size={16} color={C.text} />
                        <Text style={s.text}>{r.name}</Text>
                      </Pressable>
                    );
                  })}
              </View>
              <View style={s.addRow}>
                <TextInput
                  value={drafts[g.type] || ''}
                  onChangeText={(t) => setDrafts({ ...drafts, [g.type]: t })}
                  onSubmitEditing={() => addNew(g.type)}
                  placeholder={`Tambah ${g.title.toLowerCase()} baru`}
                  placeholderTextColor={C.dim}
                  style={s.input}
                />
                <Pressable onPress={() => addNew(g.type)} hitSlop={8}>
                  <Ionicons name="add-circle" size={28} color={C.accent} />
                </Pressable>
              </View>
            </View>
          ))}
        </ScrollView>
        <View style={s.footer}>
          <Button
            label={count ? `Simpan ${count} perubahan` : 'Belum ada perubahan'}
            onPress={() => onSave(changes)}
            disabled={!count}
          />
        </View>
      </View>
    </Modal>
  );
}

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: C.bg, paddingTop: 32 },
  bar: { flexDirection: 'row', alignItems: 'center', gap: 16, padding: 16 },
  title: { color: C.text, fontSize: 20, fontWeight: '700' },
  body: { paddingHorizontal: 16, paddingBottom: 24, gap: 20 },
  group: { color: C.dim, fontWeight: '700', marginBottom: 8 },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  chip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    backgroundColor: C.card,
    borderRadius: 16,
    paddingHorizontal: 12,
    paddingVertical: 8,
  },
  chipOn: { backgroundColor: C.accent },
  text: { color: C.text },
  addRow: { flexDirection: 'row', alignItems: 'center', gap: 8, marginTop: 8 },
  input: {
    flex: 1,
    backgroundColor: C.input,
    color: C.text,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 8,
  },
  footer: { padding: 16, paddingBottom: 32 },
});
