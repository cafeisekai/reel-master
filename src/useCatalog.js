import { File, Paths } from 'expo-file-system';
import { useCallback, useEffect, useRef, useState } from 'react';

import { fetchSyncPage } from './api';
import { emptyDb, syncDb } from './catalog';

const dbFile = () => new File(Paths.document, 'catalog.json');

async function loadDb() {
  try {
    const file = dbFile();
    return file.exists ? JSON.parse(await file.text()) : emptyDb();
  } catch (_) {
    return emptyDb(); // rusak: unduh ulang
  }
}

/** Daftar yang tersimpan di HP tampil dulu, lalu perubahan diambil. */
export function useCatalog() {
  const [db, setDb] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const current = useRef(null);
  const busy = useRef(false);
  const again = useRef(false);

  const refresh = useCallback(async () => {
    if (!current.current) return;
    // Diminta saat sinkron masih berjalan: ulangi sekali lagi setelahnya.
    if (busy.current) {
      again.current = true;
      return;
    }
    busy.current = true;
    setLoading(true);
    setError('');
    try {
      do {
        again.current = false;
        current.current = await syncDb(current.current, fetchSyncPage);
        setDb(current.current);
      } while (again.current);
      const file = dbFile();
      if (!file.exists) file.create();
      file.write(JSON.stringify(current.current));
    } catch (e) {
      setError(e?.message || String(e));
    } finally {
      busy.current = false;
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadDb().then((saved) => {
      current.current = saved;
      setDb(saved);
      refresh();
    });
  }, [refresh]);

  return { db, loading, error, refresh };
}
