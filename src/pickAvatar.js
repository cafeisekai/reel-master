import { ImageManipulator, SaveFormat } from 'expo-image-manipulator';
import * as ImagePicker from 'expo-image-picker';

import { shrink, SIZE, squareCrop } from './avatar';
import { keepOpen } from './keepOpen';

/** Pilih gambar, potong persegi, kecilkan. Mengembalikan base64 JPEG, atau null bila batal. */
export async function pickAvatar(lock) {
  const picked = await keepOpen(
    () =>
      ImagePicker.launchImageLibraryAsync({
        mediaTypes: ['images'],
        allowsEditing: true,
        aspect: [1, 1],
        quality: 1,
      }),
    lock
  );
  if (picked.canceled) return null;
  const { uri, width, height } = picked.assets[0];
  const image = await ImageManipulator.manipulate(uri)
    .crop(squareCrop(width, height)) // jaga-jaga bila hasil potongan tidak persegi
    .resize({ width: SIZE, height: SIZE })
    .renderAsync();
  const { base64 } = await shrink(async (compress) => {
    const out = await image.saveAsync({ compress, format: SaveFormat.JPEG, base64: true });
    return out.base64;
  });
  return base64;
}
