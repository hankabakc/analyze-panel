// Karneyi doğrudan PDF dosyası olarak indirir (yazdırma penceresi açılmaz).
// Sayfadaki [data-pdf-block] parçaları resme çevrilip A4 sayfalara dizilir; parça sayfa ortasından bölünmez.
// Kütüphaneler yalnızca bu fonksiyon çağrılınca yüklenir.

const MARGIN = 12; // mm
const PAGE_W = 210;
const PAGE_H = 297;
const GAP = 4; // parçalar arası, mm

export async function exportPdf(root: HTMLElement, fileName: string) {
  const [{ toJpeg, getFontEmbedCSS }, { jsPDF }] = await Promise.all([import("html-to-image"), import("jspdf")]);
  const pdf = new jsPDF({ unit: "mm", format: "a4" });
  const width = PAGE_W - 2 * MARGIN;
  const bottom = PAGE_H - MARGIN;
  const pageH = bottom - MARGIN;
  let y = MARGIN;

  // Yazı tipi bir kez gömülür; her parça için yeniden indirilmez
  const fontEmbedCSS = await getFontEmbedCSS(root).catch(() => "");
  const blocks = [...root.querySelectorAll<HTMLElement>("[data-pdf-block]")].filter(el => el.offsetParent !== null);
  for (const el of blocks) {
    // JPEG: PNG ile aynı karne ~90 MB tutuyordu
    const img = await toJpeg(el, { pixelRatio: 2, quality: 0.85, backgroundColor: "#ffffff", fontEmbedCSS });
    const height = (el.offsetHeight * width) / el.offsetWidth;
    if (y + height > bottom && y > MARGIN) {
      pdf.addPage();
      y = MARGIN;
    }
    if (height <= pageH) {
      pdf.addImage(img, "JPEG", MARGIN, y, width, height);
      y += height + GAP;
      continue;
    }
    // shortcut: bir sayfadan uzun parça sayfa kenarından kesilerek sonraki sayfaya taşar; görülürse o parçayı küçük bloklara böl
    let offset = 0;
    for (; offset < height; offset += pageH) {
      if (offset > 0) pdf.addPage();
      pdf.addImage(img, "JPEG", MARGIN, MARGIN - offset, width, height);
      // Kenar boşluklarına taşan kısım beyazla örtülür; yoksa aynı satır iki sayfada görünür
      pdf.setFillColor(255, 255, 255);
      pdf.rect(0, 0, PAGE_W, MARGIN, "F");
      pdf.rect(0, bottom, PAGE_W, MARGIN, "F");
    }
    y = MARGIN + height - (offset - pageH) + GAP;
  }

  pdf.save(fileName);
}

/** Dosya adında sorun çıkaran karakterler atılır. */
export function pdfFileName(...parts: (string | null | undefined)[]) {
  return parts.filter(Boolean).join(" - ").replace(/[\\/:*?"<>|]+/g, "").replace(/\s+/g, " ").trim() + ".pdf";
}
