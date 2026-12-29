// Aplikasi meminta cookie satu alamat: saat pemakai mengirim link ke Remoter, dan di situs layanan yang akunnya dipakai VPS
// (daftarnya di AkunLayanan.kt). Tidak ada yang disimpan di sini.
// Kedua: melengkapi nama pengguna saat akun dipilih dari kolom sandi, karena Firefox hanya mengisi sandinya.
const port = browser.runtime.connectNative("reel");

// Berjalan di halaman. Hanya di situs milik akunnya, dan hanya kolom kosong tepat sebelum kolom sandi yang sedang dipilih.
function isiNama(nama, asal) {
  const sandi = document.activeElement;
  if (location.origin !== asal || !sandi || sandi.type !== "password") return;
  const semua = [...(sandi.form || document).querySelectorAll("input")];
  const kolom = semua.slice(0, semua.indexOf(sandi)).reverse().find(i => ["text", "email", "tel"].includes(i.type) && !i.disabled && !i.readOnly && i.offsetParent);
  if (!kolom || kolom.value) return;
  kolom.value = nama;
  kolom.dispatchEvent(new Event("input", { bubbles: true }));
  kolom.dispatchEvent(new Event("change", { bubbles: true }));
}

port.onMessage.addListener(async m => {
  if (m.nama) {
    const code = `(${isiNama})(${JSON.stringify(m.nama)}, ${JSON.stringify(m.asal)})`;
    for (const t of await browser.tabs.query({ active: true })) browser.tabs.executeScript(t.id, { code, allFrames: true, matchAboutBlank: false }).catch(() => {});
    return;
  }
  let kuki = "";
  try {
    const isi = await browser.cookies.getAll({ url: m.url });
    kuki = isi.map(c => c.name + "=" + c.value).join("; ");
  } catch (e) {
    // alamat yang tidak punya cookie
  }
  port.postMessage({ id: m.id, kuki });
});
