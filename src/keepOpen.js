// Pemilih gambar Android membuat aplikasi dianggap pergi ke belakang. Tanpa pengecualian ini
// aplikasi langsung terkunci dan gambar yang dipilih hilang. Diuji dengan Node.
const LIMIT_MS = 2 * 60 * 1000;
let since = null;

export const isHeld = (now = Date.now()) => since !== null && now - since < LIMIT_MS;

/** Menjalankan `work` tanpa mengunci. Terlalu lama di luar = `onExpired` (kunci lagi). */
export async function keepOpen(work, onExpired, now = Date.now) {
  since = now();
  try {
    return await work();
  } finally {
    const expired = !isHeld(now());
    since = null;
    if (expired) onExpired?.();
  }
}
