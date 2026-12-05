// Re-copies the offline copies of supabase-js and Patrick Hand from node_modules into www/.
// Run:  npm run vendor
import { cpSync, mkdirSync } from 'node:fs';
mkdirSync('www/vendor', { recursive: true }); mkdirSync('www/fonts', { recursive: true });
cpSync('node_modules/@supabase/supabase-js/dist/umd/supabase.js', 'www/vendor/supabase.js');
for (const s of ['latin', 'latin-ext', 'vietnamese'])
  cpSync(`node_modules/@fontsource/patrick-hand/files/patrick-hand-${s}-400-normal.woff2`, `www/fonts/patrick-hand-${s}-400-normal.woff2`);
console.log('vendored');
