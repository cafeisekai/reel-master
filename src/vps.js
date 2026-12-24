// Pintu ke mesin VPS (lewat Cloudflare Tunnel). Hanya perintah dan progress, bukan video.
export const VPS = 'https://vps.cafeisekai.stream';
const TIMEOUT_MS = 90000;
const RETRY_MS = 3000;
let current = VPS;

/** Alamat VPS dari Pengaturan. Hanya https, karena kunci Admin dikirim ke sana. Kosong = bawaan. */
export function cleanBase(text) {
  const url = (text || '').trim().replace(/\/+$/, '');
  if (!url) return VPS;
  if (!/^https:\/\/[A-Za-z0-9.-]+(:\d+)?$/.test(url)) throw new Error('Alamat harus seperti https://vps.contoh.com');
  return url;
}

export function setBase(text) {
  current = cleanBase(text);
}

export async function call(key, path, body, fetchFn = fetch, base = current) {
  const stop = new AbortController();
  const timer = setTimeout(() => stop.abort(), TIMEOUT_MS);
  try {
    const res = await fetchFn(`${base}${path}`, {
      method: body === undefined ? 'GET' : 'POST',
      headers: {
        authorization: `Bearer ${key}`,
        'content-type': 'application/json',
        'cache-control': 'no-cache',
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: stop.signal,
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(typeof data.detail === 'string' ? data.detail : `VPS menjawab ${res.status}`);
    }
    return data;
  } catch (e) {
    if (e?.name === 'AbortError') throw new Error('VPS terlalu lama menjawab');
    throw e;
  } finally {
    clearTimeout(timer);
  }
}

/** Satu link per baris; baris kosong dan link kembar dibuang. */
export function parseLinks(text) {
  return [...new Set(text.split('\n').map((l) => l.trim()).filter(Boolean))];
}

/**
 * Antrean langsung lewat WebSocket. Putus = sambung lagi sendiri, kecuali kunci ditolak.
 * Mengembalikan fungsi untuk berhenti.
 */
export function watchJobs(key, onJobs, onState, Socket = WebSocket, base = current, retryMs = RETRY_MS) {
  let socket;
  let timer;
  let stopped = false;
  const open = () => {
    socket = new Socket(`${base.replace(/^http/, 'ws')}/api/ws`);
    socket.onopen = () => socket.send(JSON.stringify({ key }));
    socket.onmessage = (e) => {
      onState('');
      onJobs(JSON.parse(e.data).jobs);
    };
    socket.onclose = (e) => {
      if (stopped) return;
      if (e.code === 4401) return onState('Kunci salah. Periksa di Pengaturan.');
      onState('Sambungan ke VPS putus, mencoba lagi…');
      timer = setTimeout(open, retryMs);
    };
  };
  open();
  return () => {
    stopped = true;
    clearTimeout(timer);
    socket.close();
  };
}

const STAGES = {
  periksa: 'Periksa',
  unduh: 'Unduh',
  ekstrak: 'Ekstrak',
  formulir: 'Formulir',
  olah: 'Olah',
  upload: 'Upload',
  verifikasi: 'Verifikasi',
  catat: 'Catat',
  bersihkan: 'Bersihkan',
  selesai: 'Selesai',
};
const STATUS = {
  antre: 'antre',
  jalan: 'berjalan',
  menunggu: 'menunggu',
  jeda: 'dijeda',
  gagal: 'gagal',
};

/** Teks yang tampil untuk satu job. */
export function describe(job) {
  const stage = STAGES[job.stage] || job.stage;
  const title = job.batch || job.src[0]?.split('?')[0].split('/').filter(Boolean).pop() || 'Job';
  const state = job.stage === 'selesai' ? 'Selesai' : `${stage} · ${STATUS[job.status] || job.status}`;
  const needsForm = job.stage === 'formulir' && job.status === 'menunggu';
  const needsPassword =
    job.stage === 'ekstrak' && job.status === 'menunggu' && job.note.startsWith('Sandi arsip');
  const action = needsForm ? 'form' : needsPassword ? 'password' : null;
  const note = needsForm
    ? 'Ketuk untuk mengisi formulir'
    : needsPassword
      ? 'Arsip bersandi. Ketuk untuk mengisi sandi'
      : job.note;
  return { title: `#${job.id} ${title}`, state, note, action };
}

export const LABEL_FIELDS = [
  { type: 'country', label: 'Negara' },
  { type: 'character', label: 'Pemeran' },
  { type: 'actor', label: 'Kreator' },
  { type: 'tag', label: 'Tag' },
];

/** Isian "a, b" per jenis menjadi daftar label. */
export function labelsFrom(texts) {
  return LABEL_FIELDS.flatMap(({ type }) =>
    (texts[type] || '')
      .split(',')
      .map((name) => name.trim())
      .filter(Boolean)
      .map((name) => ({ type, name }))
  );
}

/** Tombol yang berlaku untuk job ini (aturan sama dengan di VPS). */
export function buttons(job) {
  const { stage, status } = job;
  if (stage === 'selesai') return [{ action: 'batal', label: 'Sembunyikan' }];
  const out = [];
  const waitingTimer = status === 'menunggu' && job.timer;
  if (status === 'antre' || status === 'jalan' || waitingTimer) out.push({ action: 'jeda', label: 'Jeda' });
  if (status === 'jeda') out.push({ action: 'lanjut', label: 'Lanjut' });
  if (status === 'gagal' || (status === 'menunggu' && !describe(job).action)) {
    out.push({ action: 'ulang', label: 'Ulangi' });
  }
  out.push({ action: 'batal', label: 'Batal' });
  return out;
}

/** Angka 0..1 untuk bar progress; null kalau tahap ini tidak punya angka. */
export function progress(job) {
  if (job.stage === 'unduh') {
    const m = /(\d+)%/.exec(job.note);
    return m ? Number(m[1]) / 100 : null;
  }
  const total = job.files?.length;
  if (!total) return null;
  if (job.stage === 'olah') {
    const done = job.files.filter((f) => f.state !== 'menunggu').length;
    const m = /file \d+\/\d+\s+(\d+)%/.exec(job.note);
    return Math.min(1, (done + (m ? Number(m[1]) / 100 : 0)) / total);
  }
  return job.files.filter((f) => f.state !== 'siap').length / total;
}
