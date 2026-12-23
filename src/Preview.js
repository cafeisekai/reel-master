import { Ionicons } from '@expo/vector-icons';
import { Image } from 'expo-image';
import { useVideoPlayer, VideoView } from 'expo-video';
import { Modal, Pressable, StyleSheet, Text, View } from 'react-native';

import { fileUrl, posterUrl, sizeText } from './catalog';
import { C } from './theme';

function Video({ uri }) {
  const player = useVideoPlayer(uri, (p) => p.play());
  return <VideoView player={player} style={s.media} contentFit="contain" />;
}

export default function Preview({ db, item, onClose }) {
  const labels = (item.labels || []).map((id) => db.labels[id]?.name).filter(Boolean);
  const info = [item.dim, item.width && `${item.width}×${item.height}`, sizeText(item.size)];
  return (
    <Modal visible transparent={false} animationType="fade" onRequestClose={onClose}>
      <View style={s.screen}>
        <Pressable onPress={onClose} style={s.close} hitSlop={12}>
          <Ionicons name="close" size={28} color={C.text} />
        </Pressable>
        {item.kind === 'video' ? (
          <Video uri={fileUrl(db, item)} />
        ) : (
          // Gambar bergerak memakai file asli; gambar diam cukup pratinjaunya.
          <Image
            source={item.animated ? fileUrl(db, item) : posterUrl(db, item)}
            style={s.media}
            contentFit="contain"
          />
        )}
        <Text style={s.name}>{item.name}</Text>
        <Text style={s.info}>{info.filter(Boolean).join(' · ')}</Text>
        {labels.length > 0 && <Text style={s.info}>{labels.join(', ')}</Text>}
      </View>
    </Modal>
  );
}

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: '#000', paddingTop: 40, paddingBottom: 32 },
  close: { alignSelf: 'flex-end', padding: 12 },
  media: { flex: 1 },
  name: { color: C.text, fontWeight: '600', paddingHorizontal: 16, paddingTop: 12 },
  info: { color: C.dim, paddingHorizontal: 16, paddingTop: 4 },
});
