import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';

const scriptDirectory = dirname(fileURLToPath(import.meta.url));
const repositoryRoot = resolve(scriptDirectory, '../..');
const windows = process.platform === 'win32';
const wrapper = resolve(repositoryRoot, windows ? 'gradlew.bat' : 'gradlew');
const result = spawnSync(wrapper, [':sharedLogic:jsBrowserProductionLibraryDistribution'], {
  cwd: repositoryRoot,
  shell: windows,
  stdio: 'inherit',
});

if (result.error) throw result.error;
if (result.status !== 0) process.exit(result.status ?? 1);
