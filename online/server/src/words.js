// Word lookup straight on the sorted word list text (one upper-case word per line), by binary search.
// Building a Set of 178,000 words takes about 80 ms of CPU each time a table wakes up; this needs none.
export function wordList(text) {
  const has = w => {
    let lo = 0, hi = text.length;
    while (lo < hi) {
      const mid = (lo + hi) >>> 1;
      const s = text.lastIndexOf('\n', mid - 1) + 1; // start of the line holding mid
      let e = text.indexOf('\n', s); if (e < 0) e = text.length;
      const line = text.slice(s, e);
      if (line === w) return true;
      if (line < w) lo = e + 1; else hi = s;
    }
    return false;
  };
  return { has };
}
