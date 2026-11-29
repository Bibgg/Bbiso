const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..", "node_modules");
let patched = 0;

function visit(directory) {
  if (!fs.existsSync(directory)) return;
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue;
    const full = path.join(directory, entry.name);
    if (entry.name === "iconv-lite") {
      const manifest = path.join(full, "package.json");
      if (fs.existsSync(manifest)) {
        const pkg = JSON.parse(fs.readFileSync(manifest, "utf8"));
        if (pkg.browser) {
          delete pkg.browser;
          fs.writeFileSync(manifest, JSON.stringify(pkg, null, 2) + "\n");
          patched += 1;
        }
      }
    }
    if (entry.name === "node_modules" || entry.name.startsWith("@") || entry.name !== ".bin") {
      visit(full);
    }
  }
}

visit(root);
if (patched === 0) {
  console.log("iconv-lite browser shim already absent; no patch needed.");
} else {
  console.log(`Removed incompatible browser stream shims from ${patched} iconv-lite package(s).`);
}
