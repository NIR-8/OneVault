import { readFile } from 'node:fs/promises';
import { after, before, beforeEach, test } from 'node:test';
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds
} from '@firebase/rules-unit-testing';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  setDoc,
  where
} from 'firebase/firestore';

const projectId = 'demo-onevault-rules';
const encrypted = (ts = Date.now()) => ({ ts, salt: 'test-salt', data: 'ciphertext' });
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId,
    firestore: { rules: await readFile('firestore.rules', 'utf8') }
  });
});

after(async () => {
  await env?.cleanup();
});

beforeEach(async () => {
  await env.clearFirestore();
});

async function seed(path, data) {
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), path), data);
  });
}

test('Vault owner can read only their own vault; reserved Gmail legacy owner remains supported', async () => {
  await seed('vaults/232615', { authBound: true, salt: 's', verifyToken: 'v', entries: [] });
  await seed('vaults/another-user', { authBound: true, salt: 's', verifyToken: 'v', entries: [] });

  const owner = env.authenticatedContext('vault-owner', {
    email: '232615@vault.nir8.invalid'
  }).firestore();
  const legacyOwner = env.authenticatedContext('legacy-owner', {
    email: 'tvk.manojkumar15@gmail.com'
  }).firestore();

  await assertSucceeds(getDoc(doc(owner, 'vaults/232615')));
  await assertFails(getDoc(doc(owner, 'vaults/another-user')));
  await assertSucceeds(getDoc(doc(legacyOwner, 'vaults/232615')));
  await assertFails(getDoc(doc(legacyOwner, 'vaults/another-user')));
});

test('Vault owner can advance only a well-formed session epoch', async () => {
  const owner = env.authenticatedContext('vault-owner', {
    email: '232615@vault.nir8.invalid'
  }).firestore();

  await assertSucceeds(setDoc(doc(owner, 'sessionControls/232615'), {
    epoch: 1,
    updatedAt: Date.now()
  }));
  await assertFails(setDoc(doc(owner, 'sessionControls/another-user'), {
    epoch: 1,
    updatedAt: Date.now()
  }));
  await assertFails(setDoc(doc(owner, 'sessionControls/232615'), {
    epoch: -1,
    updatedAt: Date.now()
  }));
});

test('the configured phone@calls.nir8.in identity can sync encrypted CallPilot records', async () => {
  const phone = env.authenticatedContext('phone-service', {
    email: 'phone@calls.nir8.in'
  }).firestore();

  await assertSucceeds(setDoc(doc(phone, 'calllogs/new'), encrypted()));
  await assertSucceeds(setDoc(doc(phone, 'sms/new'), encrypted()));
  await assertSucceeds(setDoc(doc(phone, 'contacts/device'), encrypted()));
  await assertSucceeds(setDoc(doc(phone, 'status/phone'), encrypted()));
});

test('the obsolete .invalid phone identity is not granted service permissions', async () => {
  const obsoletePhone = env.authenticatedContext('obsolete-phone', {
    email: 'phone@calls.nir8.invalid'
  }).firestore();

  await assertFails(setDoc(doc(obsoletePhone, 'sms/blocked'), encrypted()));
  await assertFails(setDoc(doc(obsoletePhone, 'calllogs/blocked'), encrypted()));
});

test('phone service can consume owner commands but cannot read live SMS or call logs', async () => {
  const owner = env.authenticatedContext('vault-owner', {
    email: '232615@vault.nir8.invalid'
  }).firestore();
  const phone = env.authenticatedContext('phone-service', {
    email: 'phone@calls.nir8.in'
  }).firestore();

  await assertSucceeds(setDoc(doc(owner, 'commands/cmd-1'), encrypted()));
  await assertSucceeds(getDoc(doc(phone, 'commands/cmd-1')));
  await assertSucceeds(deleteDoc(doc(phone, 'commands/cmd-1')));

  await seed('sms/live', encrypted());
  await seed('calllogs/live', encrypted());
  await assertFails(getDoc(doc(phone, 'sms/live')));
  await assertFails(getDoc(doc(phone, 'calllogs/live')));
});

test('phone service may list and prune only records older than six days', async () => {
  const phone = env.authenticatedContext('phone-service', {
    email: 'phone@calls.nir8.in'
  }).firestore();
  const now = Date.now();

  await seed('sms/old', encrypted(now - 7 * 24 * 60 * 60 * 1000));
  await seed('sms/recent', encrypted(now));

  const oldOnly = query(
    collection(phone, 'sms'),
    where('ts', '<', now - 6 * 24 * 60 * 60 * 1000)
  );
  const results = await assertSucceeds(getDocs(oldOnly));
  if (results.docs.some((item) => item.id !== 'old')) {
    throw new Error('Phone service query returned a non-expired SMS record');
  }
  await assertSucceeds(deleteDoc(doc(phone, 'sms/old')));
  await assertFails(deleteDoc(doc(phone, 'sms/recent')));
});

test('MedTime is owner-scoped and restricted to the approved collections and payload shape', async () => {
  const owner = env.authenticatedContext('medtime-user').firestore();
  const other = env.authenticatedContext('other-user').firestore();

  await assertSucceeds(setDoc(doc(owner, 'users/medtime-user/apps/medtime/medicines/one'), {
    payload: 'encrypted-payload'
  }));
  await assertSucceeds(getDoc(doc(owner, 'users/medtime-user/apps/medtime/medicines/one')));
  await assertFails(getDoc(doc(other, 'users/medtime-user/apps/medtime/medicines/one')));
  await assertFails(setDoc(doc(owner, 'users/medtime-user/apps/medtime/unknown/one'), {
    payload: 'encrypted-payload'
  }));
  await assertFails(setDoc(doc(owner, 'users/medtime-user/apps/medtime/medicines/bad'), {
    payload: 'encrypted-payload',
    extra: true
  }));
});

test('profile and calculator admin boundaries remain enforced', async () => {
  const owner = env.authenticatedContext('profile-owner').firestore();
  const other = env.authenticatedContext('profile-other').firestore();
  const admin = env.authenticatedContext('OZsXflHHvVSf3GPFjWaCkBinehG2').firestore();
  const regular = env.authenticatedContext('regular-user').firestore();

  await assertSucceeds(setDoc(doc(owner, 'users/profile-owner/profile/main'), { theme: 'dark' }));
  await assertFails(getDoc(doc(other, 'users/profile-owner/profile/main')));
  await assertSucceeds(setDoc(doc(admin, 'config/app'), { version: 1 }));
  await assertFails(setDoc(doc(regular, 'config/app'), { version: 2 }));
  await assertFails(setDoc(doc(regular, 'unlisted/private'), { value: true }));
});
