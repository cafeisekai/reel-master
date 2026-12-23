import { Pressable, StyleSheet, Text } from 'react-native';

import { C } from './theme';

export function Button({ label, onPress, color = C.accent, disabled }) {
  return (
    <Pressable
      onPress={onPress}
      disabled={disabled}
      style={[s.button, { backgroundColor: color, opacity: disabled ? 0.5 : 1 }]}
    >
      <Text style={s.buttonText}>{label}</Text>
    </Pressable>
  );
}

export const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: C.bg },
  center: { flex: 1, justifyContent: 'center', padding: 24, gap: 14 },
  title: { color: C.text, fontSize: 22, fontWeight: '700', textAlign: 'center' },
  dim: { color: C.dim, textAlign: 'center' },
  input: { backgroundColor: C.input, color: C.text, borderRadius: 8, padding: 14 },
  button: { borderRadius: 8, padding: 14, alignItems: 'center' },
  buttonText: { color: C.text, fontWeight: '600' },
});
