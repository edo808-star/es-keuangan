/* ES Keuangan — penghubung untuk versi aplikasi Android (APK).
 * Di browser biasa file ini tidak melakukan apa-apa.
 * Di APK, WebView tidak punya menu Bagikan (navigator.share) sendiri, jadi diteruskan ke Android.
 */
(function () {
  'use strict';
  if (!window.AndroidBridge) return;
  window.ES_APK = true;

  function keBase64(blob) {
    return new Promise((res, rej) => {
      const r = new FileReader();
      r.onload = () => res(String(r.result).split(',')[1] || '');
      r.onerror = () => rej(r.error);
      r.readAsDataURL(blob);
    });
  }
  window.esKeBase64 = keBase64;

  async function share(data) {
    const d = data || {};
    const files = await Promise.all((d.files || []).map(async (f) => ({
      name: f.name || 'file', type: f.type || 'application/octet-stream', data: await keBase64(f)
    })));
    window.AndroidBridge.share(d.text || '', d.title || '', JSON.stringify(files));
  }
  const def = (nama, fn) => {
    try { Object.defineProperty(navigator, nama, { value: fn, configurable: true, writable: true }); } catch (_) { navigator[nama] = fn; }
  };
  def('share', share);
  def('canShare', () => true);

  // Tombol Kembali Android: tutup dialog/lembar yang terbuka; true = sudah ditangani
  window.esKembali = function () {
    const terbuka = ['dialogOverlay', 'waOverlay', 'sheetOverlay'].some((id) => {
      const el = document.getElementById(id);
      return el && !el.hidden;
    });
    if (terbuka) document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    return terbuka;
  };

  // Kembali dari aplikasi lain (WhatsApp): pastikan event visibilitychange terpicu sekali
  let terakhir = 0;
  document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') terakhir = Date.now(); });
  document.addEventListener('es-resume', () => {
    setTimeout(() => {
      if (Date.now() - terakhir > 800) document.dispatchEvent(new Event('visibilitychange'));
    }, 300);
  });
})();
