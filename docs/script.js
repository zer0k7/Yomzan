'use strict';

const repository = 'https://github.com/zer0k7/Yomzan';
const releaseAPI = 'https://api.github.com/repos/zer0k7/Yomzan/releases/latest';
const versionPattern = /^v\d+\.\d+\.\d+$/;
const downloads = document.querySelectorAll('[data-apk]');
const statusLines = document.querySelectorAll('[data-status]');
const notes = document.querySelector('#release-notes');
const published = document.body.dataset;
let checking;

function statusText(message) {
  statusLines.forEach(line => { line.textContent = message; });
}

function showRelease(tag, date, bytes, body) {
  const file = `yomzan-${tag}.apk`;
  for (const link of downloads) {
    link.href = `${repository}/releases/download/${tag}/${file}`;
    link.download = file;
    link.querySelector('span').textContent = link.dataset.label;
  }

  const parts = [tag];
  if (bytes) parts.push(`${(bytes / 1048576).toFixed(1)} MiB`);
  if (date && Number.isFinite(Date.parse(date))) {
    parts.push(new Date(date).toLocaleDateString('en-GB', {
      day: 'numeric', month: 'short', year: 'numeric', timeZone: 'Asia/Kolkata'
    }));
  }
  statusText(parts.join(' · '));

  notes.hidden = false;
  notes.querySelector('a').href = `${repository}/releases/tag/${tag}`;
  const list = notes.querySelector('ul');
  list.replaceChildren();
  const highlights = (body || '').split(/^## Verification & Integrity/m)[0];
  for (const line of highlights.split(/\r?\n/)) {
    if (!/^[-*] /.test(line)) continue;
    const item = document.createElement('li');
    item.textContent = line.slice(2).replace(/\*\*|`/g, '').replace(/\[([^\]]+)\]\([^)]+\)/g, '$1');
    list.append(item);
    if (list.children.length === 6) break;
  }
}

async function lookup() {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 6000);
  try {
    const response = await fetch(releaseAPI, { signal: controller.signal, cache: 'no-cache' });
    if (!response.ok && response.status !== 404) throw new Error('Release lookup failed');
    const release = response.ok ? await response.json() : {};
    const tag = release.tag_name;
    const apk = release.assets?.find(asset => asset.name === `yomzan-${tag}.apk` && asset.size > 0);
    if (!release.draft && !release.prerelease && versionPattern.test(tag) && apk) {
      showRelease(tag, release.published_at, apk.size, release.body);
      return;
    }
    if (!downloads[0].download) statusText('The first Yomzan APK is coming soon.');
  } catch {
    if (!downloads[0].download) statusText('Couldn’t check for a download. Tap to retry.');
  } finally {
    clearTimeout(timer);
  }
}

function refresh() {
  if (!checking) checking = lookup().finally(() => { checking = null; });
  return checking;
}

// Use the workflow’s signed release immediately, even during GitHub API outages.
if (versionPattern.test(published.version)) {
  showRelease(published.version, published.releaseDate);
} else {
  statusText('Checking for the latest APK…');
}
refresh();

for (const link of downloads) {
  link.addEventListener('click', async event => {
    if (link.download) return; // A native file link preserves the browser’s download handling.
    event.preventDefault();
    if (link.getAttribute('aria-busy') === 'true') return;
    downloads.forEach(button => button.setAttribute('aria-busy', 'true'));
    statusText('Checking for the latest APK…');
    await refresh();
    downloads.forEach(button => button.removeAttribute('aria-busy'));
    if (link.download) link.click();
    else {
      downloads.forEach(button => { button.querySelector('span').textContent = 'Check again'; });
      if (link.closest('header')) document.querySelector('#availability').scrollIntoView({block: 'center'});
    }
  });
}

const features = document.querySelectorAll('.feature');
const previews = document.querySelectorAll('.preview img');
for (const feature of features) {
  feature.addEventListener('toggle', () => {
    if (!feature.open) return;
    for (const item of features) {
      if (item !== feature) item.open = false;
    }
    for (const preview of previews) {
      preview.hidden = preview.id !== feature.dataset.screen;
    }
  });
}
