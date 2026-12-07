// Prints the pixel size of PNG files (reads the IHDR chunk) and fails if docs/cover.png is not 1600x1200.
import { readFileSync } from 'node:fs';

const files = process.argv.slice(2);
let ok = true;
for (const file of files) {
  const buf = readFileSync(file);
  if (buf.toString('ascii', 1, 4) !== 'PNG') throw new Error(`${file} is not a PNG`);
  const width = buf.readUInt32BE(16);
  const height = buf.readUInt32BE(20);
  console.log(`${file}: ${width}x${height}`);
  if (file.endsWith('cover.png') && (width !== 1600 || height !== 1200)) ok = false;
}
if (!ok) {
  console.error('cover.png must be exactly 1600x1200');
  process.exit(1);
}
