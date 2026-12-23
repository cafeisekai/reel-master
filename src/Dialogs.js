import { useState } from 'react';
import {
  KeyboardAvoidingView,
  Modal,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';

import { C } from './theme';
import { Button } from './ui';

function Sheet({ title, onClose, children }) {
  return (
    <Modal visible transparent animationType="fade" onRequestClose={onClose}>
      <KeyboardAvoidingView behavior="padding" style={s.fill}>
        <Pressable style={s.shade} onPress={onClose} />
        <View style={s.sheet}>
          <Text style={s.title} numberOfLines={1}>
            {title}
          </Text>
          {children}
        </View>
      </KeyboardAvoidingView>
    </Modal>
  );
}

/** options: [{ label, onPress, danger, indent }] */
export function Menu({ title, options, onClose }) {
  return (
    <Sheet title={title} onClose={onClose}>
      <ScrollView style={s.list}>
        {options.map((o) => (
          <Pressable
            key={o.key || o.label}
            onPress={o.onPress}
            style={[s.option, { paddingLeft: 8 + (o.indent || 0) * 20 }]}
          >
            <Text style={[s.optionText, o.danger && { color: C.danger }]}>{o.label}</Text>
          </Pressable>
        ))}
      </ScrollView>
    </Sheet>
  );
}

export function Prompt({ title, initial = '', onSubmit, onClose }) {
  const [text, setText] = useState(initial);
  return (
    <Sheet title={title} onClose={onClose}>
      <TextInput value={text} onChangeText={setText} style={s.input} autoFocus />
      <Button label="Simpan" onPress={() => onSubmit(text.trim())} disabled={!text.trim()} />
    </Sheet>
  );
}

const s = StyleSheet.create({
  fill: { flex: 1, justifyContent: 'flex-end' },
  shade: { ...StyleSheet.absoluteFillObject, backgroundColor: '#0009' },
  sheet: {
    backgroundColor: C.bg,
    borderTopLeftRadius: 16,
    borderTopRightRadius: 16,
    padding: 16,
    paddingBottom: 32,
    gap: 12,
  },
  title: { color: C.text, fontSize: 17, fontWeight: '700' },
  list: { maxHeight: 360 },
  option: { paddingVertical: 14, paddingRight: 8 },
  optionText: { color: C.text, fontSize: 15 },
  input: { backgroundColor: C.input, color: C.text, borderRadius: 8, padding: 14 },
});
