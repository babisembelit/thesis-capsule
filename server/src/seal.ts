import {
  address,
  appendTransactionMessageInstruction,
  assertIsAddress,
  compileTransaction,
  createKeyPairSignerFromBytes,
  createTransactionMessage,
  getAddressEncoder,
  getBase64EncodedWireTransaction,
  getCompiledTransactionMessageDecoder,
  getTransactionDecoder,
  partiallySignTransaction,
  pipe,
  setTransactionMessageFeePayer,
  setTransactionMessageLifetimeUsingBlockhash,
  signatureBytes,
  verifySignature,
  type Address,
  type Blockhash,
  type KeyPairSigner,
} from "@solana/kit";

export const MEMO_PROGRAM = address("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr");
export const COMPUTE_BUDGET_PROGRAM = address("ComputeBudget111111111111111111111111111111");
/** Wallets may add a priority fee, which our fee payer pays. This is the most we accept per seal. */
export const MAX_PRIORITY_FEE_LAMPORTS = 100_000n;
const DEFAULT_UNITS_PER_INSTRUCTION = 200_000n;
const MEMO_PREFIX = "thesis-capsule:v1:";
const MEMO_PATTERN = /^thesis-capsule:v1:[0-9a-f]{64}$/;

export class SealError extends Error {}

/** The secret is the JSON byte array written by `solana-keygen`. */
export async function loadFeePayer(secret: string): Promise<KeyPairSigner> {
  return createKeyPairSignerFromBytes(new Uint8Array(JSON.parse(secret)));
}

type Lifetime = Readonly<{ blockhash: Blockhash; lastValidBlockHeight: bigint }>;

/** Unsigned memo transaction: the server pays the fee, the owner is a required signer. */
export function buildSeal(feePayer: Address, owner: string, fingerprint: string, lifetime: Lifetime): string {
  try {
    assertIsAddress(owner);
  } catch {
    throw new SealError("owner is not a Solana address");
  }
  if (owner === feePayer) throw new SealError("owner cannot be the fee payer");
  const memo = MEMO_PREFIX + fingerprint;
  if (!MEMO_PATTERN.test(memo)) throw new SealError("fingerprint must be 64 lowercase hex characters");

  const message = pipe(
    createTransactionMessage({ version: 0 }),
    (m) => setTransactionMessageFeePayer(feePayer, m),
    (m) => setTransactionMessageLifetimeUsingBlockhash(lifetime, m),
    (m) =>
      appendTransactionMessageInstruction(
        {
          programAddress: MEMO_PROGRAM,
          accounts: [{ address: owner as Address, role: 2 /* READONLY_SIGNER */ }],
          data: new TextEncoder().encode(memo),
        },
        m,
      ),
  );
  return getBase64EncodedWireTransaction(compileTransaction(message));
}

/**
 * Adds the fee payer's signature, but only to one seal memo plus a capped compute budget, and only
 * once the owner has signed it. Anything else could spend the fee payer's SOL.
 * The Seeker wallet changes the transaction before it signs, so an exact match is not possible.
 */
export async function cosignSeal(feePayer: KeyPairSigner, wireTransaction: string) {
  let transaction;
  let message;
  try {
    transaction = getTransactionDecoder().decode(Uint8Array.from(atob(wireTransaction), (c) => c.charCodeAt(0)));
    message = getCompiledTransactionMessageDecoder().decode(transaction.messageBytes);
  } catch {
    throw new SealError("transaction could not be read");
  }

  if (message.version !== 0) throw new SealError("unexpected transaction version");
  const { staticAccounts, instructions, header } = message;
  if ("addressTableLookups" in message && message.addressTableLookups?.length) {
    throw new SealError("address lookup tables are not allowed");
  }
  if (staticAccounts[0] !== feePayer.address) throw new SealError("unexpected fee payer");
  if (header.numSignerAccounts !== 2) throw new SealError("unexpected signers");

  let memo: string | undefined;
  let unitLimit: bigint | undefined;
  let unitPrice: bigint | undefined;
  for (const { programAddressIndex, accountIndices = [], data = new Uint8Array() } of instructions) {
    const program = staticAccounts[programAddressIndex];
    const bytes = new Uint8Array(data);
    const view = new DataView(bytes.buffer);
    if (program === MEMO_PROGRAM && memo === undefined) {
      if (accountIndices.length !== 1 || accountIndices[0] !== 1) throw new SealError("the owner must sign the memo");
      memo = new TextDecoder().decode(bytes);
    } else if (program === COMPUTE_BUDGET_PROGRAM && bytes[0] === 2 && bytes.length === 5 && unitLimit === undefined) {
      unitLimit = BigInt(view.getUint32(1, true));
    } else if (program === COMPUTE_BUDGET_PROGRAM && bytes[0] === 3 && bytes.length === 9 && unitPrice === undefined) {
      unitPrice = view.getBigUint64(1, true);
    } else {
      // Public on-chain data only: which program a wallet added, so we can decide about it.
      console.warn("refused instruction", program, Array.from(bytes.slice(0, 16)).join(","));
      throw new SealError(`instruction not allowed: ${program}`);
    }
  }
  if (memo === undefined || !MEMO_PATTERN.test(memo)) throw new SealError("unexpected memo");

  // The price is in millionths of a lamport per compute unit.
  const units = unitLimit ?? DEFAULT_UNITS_PER_INSTRUCTION * BigInt(instructions.length);
  const priorityFee = ((unitPrice ?? 0n) * units + 999_999n) / 1_000_000n;
  console.log("wallet compute budget", `limit=${unitLimit ?? "none"} price=${unitPrice ?? "none"} fee=${priorityFee}`);
  if (priorityFee > MAX_PRIORITY_FEE_LAMPORTS) throw new SealError("the priority fee is too high");

  const owner = staticAccounts[1];
  const ownerSignature = transaction.signatures[owner];
  if (!ownerSignature) throw new SealError("the owner has not signed");
  const ownerKey = await crypto.subtle.importKey(
    "raw",
    new Uint8Array(getAddressEncoder().encode(owner)),
    "Ed25519",
    true,
    ["verify"],
  );
  if (!(await verifySignature(ownerKey, signatureBytes(ownerSignature), transaction.messageBytes))) {
    throw new SealError("the owner's signature is not valid");
  }

  const signed = await partiallySignTransaction([feePayer.keyPair], transaction);
  return { owner, memo, wire: getBase64EncodedWireTransaction(signed) };
}
