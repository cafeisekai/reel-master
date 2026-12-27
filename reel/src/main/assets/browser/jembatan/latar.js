// Aplikasi meminta cookie satu alamat, hanya saat pemakai mengirim link ke Remoter. Tidak ada yang disimpan di sini.
const port = browser.runtime.connectNative("reel");
port.onMessage.addListener(async m => {
  let kuki = "";
  try {
    const isi = await browser.cookies.getAll({ url: m.url });
    kuki = isi.map(c => c.name + "=" + c.value).join("; ");
  } catch (e) {
    // alamat yang tidak punya cookie
  }
  port.postMessage({ id: m.id, kuki });
});
