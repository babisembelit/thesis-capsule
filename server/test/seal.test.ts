import {
  address,
  appendTransactionMessageInstructions,
  blockhash,
  compileTransaction,
  createTransactionMessage,
  generateKeyPairSigner,
  getBase64EncodedWireTransaction,
  getTransactionDecoder,
  partiallySignTransaction,
  pipe,
  setTransactionMessageFeePayer,
  setTransactionMessageLifetimeUsingBlockhash,
  type Instruction,
  type KeyPairSigner,
} from "@solana/kit";
import { beforeAll, describe, expect, it } from "vitest";
import { buildSeal, COMPUTE_BUDGET_PROGRAM, cosignSeal, MEMO_PROGRAM } from "../src/seal";

const lifetime = { blockhash: blockhash("GES9DbknWSchpoEFpzmBViJ1JKsiNYc5szdfDLacNJdF"), lastValidBlockHeight: 1n };
const fingerprint = "ab".repeat(32);
const decode = (wire: string) => getTransactionDecoder().decode(Uint8Array.from(Buffer.from(wire, "base64")));

let payer: KeyPairSigner;
let owner: KeyPairSigner;
beforeAll(async () => {
  payer = await generateKeyPairSigner();
  owner = await generateKeyPairSigner();
});

const signAsOwner = async (wire: string) =>
  getBase64EncodedWireTransaction(await partiallySignTransaction([owner.keyPair], decode(wire)));

const custom = (feePayer: string, instructions: Instruction[]) =>
  getBase64EncodedWireTransaction(
    compileTransaction(
      pipe(
        createTransactionMessage({ version: 0 }),
        (m) => setTransactionMessageFeePayer(address(feePayer), m),
        (m) => setTransactionMessageLifetimeUsingBlockhash(lifetime, m),
        (m) => appendTransactionMessageInstructions(instructions, m),
      ),
    ),
  );

const memo = (text: string): Instruction => ({
  programAddress: MEMO_PROGRAM,
  accounts: [{ address: owner.address, role: 2 }],
  data: new TextEncoder().encode(text),
});

const unitLimit = (units: number): Instruction => {
  const data = new Uint8Array(5);
  data[0] = 2;
  new DataView(data.buffer).setUint32(1, units, true);
  return { programAddress: COMPUTE_BUDGET_PROGRAM, data };
};
const unitPrice = (microLamports: bigint): Instruction => {
  const data = new Uint8Array(9);
  data[0] = 3;
  new DataView(data.buffer).setBigUint64(1, microLamports, true);
  return { programAddress: COMPUTE_BUDGET_PROGRAM, data };
};

describe("seal", () => {
  it("accepts a compute budget added by the wallet, up to the fee cap", async () => {
    const seal = memo(`thesis-capsule:v1:${fingerprint}`);
    const cosign = async (...instructions: Instruction[]) =>
      cosignSeal(payer, await signAsOwner(custom(payer.address, instructions)));
    expect((await cosign(unitLimit(100_000), unitPrice(1_000_000n), seal)).owner).toBe(owner.address); // exactly 100,000 lamports
    await expect(cosign(unitLimit(100_000), unitPrice(1_000_001n), seal)).rejects.toThrow("too high");
    await expect(cosign(unitPrice(10_000_000n), seal)).rejects.toThrow("too high"); // no limit: assume the default
    await expect(cosign(unitLimit(1), unitLimit(1_400_000), unitPrice(1n), seal)).rejects.toThrow("not allowed");
    await expect(cosign(seal, seal)).rejects.toThrow("not allowed");
    await expect(cosignSeal(payer, custom(payer.address, [unitLimit(1)]))).rejects.toThrow("unexpected signers");
  });

  it("co-signs a seal the owner signed, with both signatures present", async () => {
    const result = await cosignSeal(payer, await signAsOwner(buildSeal(payer.address, owner.address, fingerprint, lifetime)));
    expect(result.owner).toBe(owner.address);
    expect(result.memo).toBe(`thesis-capsule:v1:${fingerprint}`);
    expect(Object.values(decode(result.wire).signatures).every(Boolean)).toBe(true);
  });

  it("refuses a seal the owner did not sign", async () => {
    await expect(cosignSeal(payer, buildSeal(payer.address, owner.address, fingerprint, lifetime))).rejects.toThrow("has not signed");
  });

  it("refuses a signature that belongs to another transaction", async () => {
    const other = decode(await signAsOwner(buildSeal(payer.address, owner.address, "cd".repeat(32), lifetime)));
    const target = decode(buildSeal(payer.address, owner.address, fingerprint, lifetime));
    const forged = getBase64EncodedWireTransaction({ ...target, signatures: other.signatures });
    await expect(cosignSeal(payer, forged)).rejects.toThrow("not valid");
  });

  it("refuses a transfer out of the fee payer", async () => {
    const transfer: Instruction = {
      programAddress: address("11111111111111111111111111111111"),
      accounts: [{ address: payer.address, role: 3 }, { address: owner.address, role: 3 }],
      data: new Uint8Array([2, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0]),
    };
    await expect(cosignSeal(payer, await signAsOwner(custom(payer.address, [transfer])))).rejects.toThrow("not allowed");
    await expect(
      cosignSeal(payer, await signAsOwner(custom(payer.address, [memo(`thesis-capsule:v1:${fingerprint}`), transfer]))),
    ).rejects.toThrow("not allowed");
  });

  it("refuses other memo text and other fee payers", async () => {
    await expect(cosignSeal(payer, await signAsOwner(custom(payer.address, [memo("hello")])))).rejects.toThrow("unexpected memo");
    const stranger = await generateKeyPairSigner();
    const wire = await signAsOwner(buildSeal(stranger.address, owner.address, fingerprint, lifetime));
    await expect(cosignSeal(payer, wire)).rejects.toThrow("fee payer");
  });

  it("refuses bad input", async () => {
    expect(() => buildSeal(payer.address, "nope", fingerprint, lifetime)).toThrow("address");
    expect(() => buildSeal(payer.address, owner.address, "AB", lifetime)).toThrow("fingerprint");
    expect(() => buildSeal(payer.address, payer.address, fingerprint, lifetime)).toThrow("fee payer");
    await expect(cosignSeal(payer, "@@")).rejects.toThrow("could not be read");
  });
});
