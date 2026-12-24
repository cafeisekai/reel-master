import * as SecureStore from 'expo-secure-store';

import { post } from './api';
import { errorText } from './folders';

export const KEY_NAME = 'reeloff_admin_key';
export const VPS_NAME = 'reeloff_vps_url';

/** Mengirim perubahan ke server. Gagal = lempar pesan yang bisa dibaca. */
export async function change(path, body) {
  const key = await SecureStore.getItemAsync(KEY_NAME);
  if (!key) throw new Error('Kunci Admin belum disimpan. Buka pengaturan.');
  const { status, data } = await post(key, path, body);
  if (status !== 200) throw new Error(errorText(status, data));
  return data;
}
