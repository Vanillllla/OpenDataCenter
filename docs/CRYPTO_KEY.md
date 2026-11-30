# 0.7.3.1-alpha — Crypto Key

## Gameplay

A single-stack USB key, no durability or power. ODNS sells blank keys for a provisional 20 NCoin base price; the existing global multiplier applies. No recipe. Creative inventory also supplies blank keys. No right-click action, USB slot or user-facing transfer is available in this stage. No wallets are created by purchase. The next update will initialize a key on insertion.

A key has no player owner. An activated copy references the same wallet, never duplicates its money. Losing/destroying all copies loses access, not the account; theft/transfer grants access. No PIN, recovery or revocation mechanism.

## Credential and storage

CryptoCredential generates 32 random bytes with SecureRandom. Public UUID is derived from a domain-separated SHA-256 digest (122-bit UUID space); verifier is a different domain-separated SHA-256 digest. The server persists only the verifier, not the raw secret, and uses constant-time digest comparison. NBT ODCCrypto contains Version=1, State=1 (pending) or 2 (active), Wallet UUID, Secret byte array. No balance or history. Client model/tooltip state is structural, not proof of authorization. Full public UUID is shown, never the secret.

EconomyStore keeps the same v1 header and adds optional versioned KEY1 extension to frames containing credential registrations. Old frames without extension remain readable. CRC and sequence cover the extension; account and verifier are written in one fsynced frame. Checkpoint includes verifiers. Older binaries reject extended frames: back up the entire world before updating; do not downgrade after initialization. Old uncredentialed CRYPTO_WALLET accounts remain inaccessible and are not automatically assigned. Different worlds have independent stores.

## Trusted API for 0.7.3.2

Server-thread calls only, actual stack in authorized slot:
1. CryptoKeyAccess.prepare(world, stack): validates and assigns pending credential only if blank. Mark owning inventory dirty and durably persist pending stack where possible.
2. CryptoKeyAccess.initialize(world, stack): commits wallet+verifier idempotently; changes pending state to active only after successful commit. Mark inventory dirty again.
3. CryptoKeyAccess.authenticate(world, stack): returns current immutable account or null, no write. Rejects invalid/foreign active key. History(world, stack, offset, count) uses bounded ledger history (max 128/page).
4. CryptoKeyAccess.deposit(world, stack, center, owner, nonce, amount, tick): trusted server adapter; validates active credential and DC ownership, atomic KriptoCoin transfer, stable receipt key. No packet exposes it yet. Future GUI must independently check live terminal, powered state, verified center, actual player access, active container and fresh nonce bound to current slot/key. No exchange operations.

Pending credential retry after restart resolves the same wallet. If Minecraft crashes before even the pending NBT becomes durable, an empty orphan account can remain; no paid balance is duplicated. Do not expose deposits until active credential persistence is confirmed by the integrating slot. Vanilla inventory/chunk saves and financial WAL are not one transaction. Copying active NBT or using privileged creative/admin operations can duplicate access, never the server balance. Standard Minecraft item synchronization may expose the secret to a client possessing the item; no guarantee against credential copying by that client or server operators. Never send secrets in custom wallet packets, model updates, logs or diagnostic messages. No scanning/ticking of keys; indexed authorization on demand.

## Verification

Standalone CryptoCredentialTest checks legacy frames, wallet creation, wrong/missing keys, two wallets, replay, owner checks, concurrent transfer, snapshot/reopen and torn activation. Forge CryptoKeyNBTTest covers actual NBT state and pending replay. Asset validator checks model geometry, activation override, localized names and no recipe. Game appearance, dedicated server and Cleanroom still need testing; no claim of actual playtesting. USB integration and activation through gameplay are intentionally deferred.

## 0.7.3.2 — USB integration
The placed laptop and DataOS terminal now persist one physical Crypto Key each. Only presence is included in public tile sync. Wallet transfers require the current server slot and one-use revision-bound token. Portable laptop market stays available without USB. See [integration details](CRYPTO_WALLET_INTEGRATION.md).
