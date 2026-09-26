// Ambiguous characters (0/O, 1/l/I) are left out because generated passwords get read out or
// copied to other people.
const LOWER = "abcdefghijkmnpqrstuvwxyz";
const UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
const DIGITS = "23456789";
const SYMBOLS = "!@#$%^&*";
const ALPHABET = LOWER + UPPER + DIGITS + SYMBOLS;

function randomIndex(max: number): number {
  // Rejection sampling so every character is equally likely (no modulo bias).
  const limit = Math.floor(0x100000000 / max) * max;
  const buffer = new Uint32Array(1);
  do {
    crypto.getRandomValues(buffer);
  } while (buffer[0] >= limit);
  return buffer[0] % max;
}

export function generatePassword(length = 16): string {
  for (;;) {
    const candidate = Array.from({ length }, () => ALPHABET[randomIndex(ALPHABET.length)]).join("");
    const hasAllClasses = [LOWER, UPPER, DIGITS, SYMBOLS].every((set) =>
      [...candidate].some((ch) => set.includes(ch))
    );
    if (hasAllClasses) return candidate;
  }
}
