#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
KWS_DIR="${ROOT_DIR}/app/src/main/assets/models/kws"
STT_DIR="${ROOT_DIR}/app/src/main/assets/models/stt"
PARAKEET_DIR="${ROOT_DIR}/app/src/main/assets/models/parakeet"

KWS_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/kws-models/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01.tar.bz2"
STT_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.en.tar.bz2"
PARAKEET_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2"

WORK_DIR="$(mktemp -d)"
cleanup() {
    rm -rf "${WORK_DIR}"
}
trap cleanup EXIT

log() {
    printf '[download_models] %s\n' "$*"
}

warn() {
    printf '[download_models] WARNING: %s\n' "$*" >&2
}

download_file() {
    local url="$1"
    local dest="$2"
    if command -v curl >/dev/null 2>&1; then
        curl -fL --retry 3 --retry-delay 2 -o "${dest}" "${url}"
    elif command -v wget >/dev/null 2>&1; then
        wget -O "${dest}" "${url}"
    else
        printf 'Error: neither curl nor wget is installed.\n' >&2
        exit 1
    fi
}

pick_onnx_file() {
    local search_root="$1"
    local prefix="$2"
    local found
    found="$(find "${search_root}" -type f -name "${prefix}*.int8.onnx" | sort | head -n 1 || true)"
    if [[ -z "${found}" ]]; then
        found="$(find "${search_root}" -type f -name "${prefix}*.onnx" | sort | head -n 1 || true)"
    fi
    printf '%s' "${found}"
}

install_whisper_assets() {
    local extract_dir="$1"
    local target_dir="$2"

    mkdir -p "${target_dir}"

    local encoder decoder tokens
    encoder="$(find "${extract_dir}" -type f -name "*encoder*.int8.onnx" | sort | head -n 1 || true)"
    if [[ -z "${encoder}" ]]; then
        encoder="$(find "${extract_dir}" -type f -name "*encoder*.onnx" | sort | head -n 1 || true)"
    fi
    decoder="$(find "${extract_dir}" -type f -name "*decoder*.int8.onnx" | sort | head -n 1 || true)"
    if [[ -z "${decoder}" ]]; then
        decoder="$(find "${extract_dir}" -type f -name "*decoder*.onnx" | sort | head -n 1 || true)"
    fi
    tokens="$(find "${extract_dir}" -type f -name "*tokens.txt" | sort | head -n 1 || true)"

    if [[ -z "${encoder}" || -z "${decoder}" || -z "${tokens}" ]]; then
        printf 'Error: extracted Whisper archive in %s is missing required files.\n' "${extract_dir}" >&2
        exit 1
    fi

    rm -f "${target_dir}"/*.onnx "${target_dir}"/tokens.txt "${target_dir}"/bpe.* "${target_dir}"/hotwords.txt
    cp -f "${encoder}" "${target_dir}/encoder.int8.onnx"
    cp -f "${decoder}" "${target_dir}/decoder.int8.onnx"
    cp -f "${tokens}" "${target_dir}/tokens.txt"
}

install_transducer_assets() {
    local extract_dir="$1"
    local target_dir="$2"

    mkdir -p "${target_dir}"

    local encoder decoder joiner tokens bpe_model bpe_vocab
    encoder="$(pick_onnx_file "${extract_dir}" "encoder")"
    decoder="$(pick_onnx_file "${extract_dir}" "decoder")"
    joiner="$(pick_onnx_file "${extract_dir}" "joiner")"
    tokens="$(find "${extract_dir}" -type f -name "tokens.txt" | sort | head -n 1 || true)"
    bpe_model="$(find "${extract_dir}" -type f -name "bpe.model" | sort | head -n 1 || true)"
    bpe_vocab="$(find "${extract_dir}" -type f -name "bpe.vocab" | sort | head -n 1 || true)"

    if [[ -z "${encoder}" || -z "${decoder}" || -z "${joiner}" || -z "${tokens}" ]]; then
        printf 'Error: extracted archive in %s is missing required transducer files.\n' "${extract_dir}" >&2
        exit 1
    fi

    rm -f "${target_dir}"/encoder*.onnx "${target_dir}"/decoder*.onnx "${target_dir}"/joiner*.onnx "${target_dir}"/bpe.model "${target_dir}"/bpe.vocab
    cp -f "${encoder}" "${target_dir}/"
    cp -f "${decoder}" "${target_dir}/"
    cp -f "${joiner}" "${target_dir}/"
    cp -f "${tokens}" "${target_dir}/tokens.txt"

    if [[ -n "${bpe_model}" ]]; then
        cp -f "${bpe_model}" "${target_dir}/bpe.model"
    fi
    if [[ -n "${bpe_vocab}" ]]; then
        cp -f "${bpe_vocab}" "${target_dir}/bpe.vocab"
    fi
}

generate_kws_keywords() {
    local kws_dir="$1"
    local tokens_path="${kws_dir}/tokens.txt"
    local bpe_model_path="${kws_dir}/bpe.model"
    local keywords_path="${kws_dir}/keywords.txt"

    if ! command -v python3 >/dev/null 2>&1; then
        warn "python3 is not available; cannot tokenize KWS wake phrases into ${keywords_path}."
        cat <<EOF >&2
Fallback instructions for KWS keywords.txt:
  1. Install Python 3 + sentencepiece (or sherpa-onnx):
       pip install sentencepiece sherpa-onnx
  2. Tokenize phrases using sherpa-onnx:
       printf 'HEY HELONE\nHEY RIDER\n' > /tmp/keywords_raw.txt
       sherpa-onnx-cli text2token \\
         --tokens "${tokens_path}" \\
         --tokens-type bpe \\
         --bpe-model "${bpe_model_path}" \\
         /tmp/keywords_raw.txt "${keywords_path}"
EOF
        return 1
    fi

    python3 - "${tokens_path}" "${bpe_model_path}" "${keywords_path}" <<'PYEOF'
import os
import sys

tokens_path, bpe_model_path, keywords_path = sys.argv[1:4]
phrases = ["HEY HELONE", "HEY RIDER"]

tokens = set()
has_upper = False
has_lower = False
has_sp_space = False

with open(tokens_path, "r", encoding="utf-8") as f:
    for raw_line in f:
        parts = raw_line.strip().split()
        if not parts:
            continue
        tok = parts[0]
        tokens.add(tok)
        if tok.startswith("\u2581"):
            has_sp_space = True
        if not (tok.startswith("<") and tok.endswith(">")):
            for ch in tok:
                if ch.isalpha():
                    if ch.isupper():
                        has_upper = True
                    elif ch.islower():
                        has_lower = True

def adapt_case(text: str) -> str:
    if has_upper and not has_lower:
        return text.upper()
    if has_lower and not has_upper:
        return text.lower()
    return text

def tokenize_with_sentencepiece(phrase: str):
    if not os.path.isfile(bpe_model_path):
        return None
    try:
        import sentencepiece as spm
    except ImportError:
        return None
    sp = spm.SentencePieceProcessor(model_file=bpe_model_path)
    pieces = sp.encode(adapt_case(phrase), out_type=str)
    if pieces and all(p in tokens for p in pieces):
        return pieces
    return None

def dp_segment_word(word: str):
    target = ("\u2581" + word) if has_sp_space else word
    n = len(target)
    dp = [None] * (n + 1)
    dp[0] = (0, 0, [])
    for i in range(n):
        if dp[i] is None:
            continue
        cur_count, cur_neg_sq, cur_list = dp[i]
        for j in range(i + 1, n + 1):
            piece = target[i:j]
            if piece in tokens:
                cand = (cur_count + 1, cur_neg_sq - (j - i) ** 2, cur_list + [piece])
                if dp[j] is None or cand[:2] < dp[j][:2]:
                    dp[j] = cand
    if dp[n] is None:
        return None
    return dp[n][2]

def tokenize_with_tokens_dp(phrase: str):
    adapted = adapt_case(phrase)
    result = []
    for word in adapted.split():
        segs = dp_segment_word(word)
        if segs is None:
            return None
        result.extend(segs)
    return result

used_fallback_dp = False
lines = []
for phrase in phrases:
    pieces = tokenize_with_sentencepiece(phrase)
    if pieces is None:
        pieces = tokenize_with_tokens_dp(phrase)
        if pieces is None:
            print(
                f"ERROR: Could not tokenize '{phrase}' against {tokens_path}.",
                file=sys.stderr,
            )
            print(
                "Fallback: install sentencepiece (`pip install sentencepiece`) or run:\n"
                f"  sherpa-onnx-cli text2token --tokens '{tokens_path}' --tokens-type bpe "
                f"--bpe-model '{bpe_model_path}' <raw.txt> '{keywords_path}'",
                file=sys.stderr,
            )
            sys.exit(1)
        used_fallback_dp = True
    label = phrase.replace(" ", "_")
    lines.append(f"{' '.join(pieces)} @{label}")

# Add phonetic variants for "HEY HELONE" when using DP fallback against GigaSpeech BPE
if used_fallback_dp and any(p == "HEY HELONE" for p in phrases):
    extra_helone = [
        ("▁HE Y ▁HE L ON", "@HEY_HELONE"),
        ("▁HE Y ▁HE LO N", "@HEY_HELONE"),
        ("▁HE Y ▁HE LL O", "@HEY_HELONE"),
        ("▁HE Y ▁HE LL ON", "@HEY_HELONE"),
        ("▁HE Y ▁A L ONE", "@HEY_HELONE"),
        ("▁HE Y ▁A LO NE", "@HEY_HELONE"),
        ("▁HE ▁HE L ON", "@HEY_HELONE"),
        ("▁HE ▁A L ONE", "@HEY_HELONE"),
        ("▁HE Y ▁RI D ER", "@HEY_RIDER"),
        ("▁HE Y ▁RI DE R", "@HEY_RIDER"),
        ("▁HE Y ▁RIGHT ER", "@HEY_RIDER"),
        ("▁HE Y ▁W RI TER", "@HEY_RIDER"),
        ("▁HE ▁RIGHT ER", "@HEY_RIDER"),
        ("▁HE ▁RI DER", "@HEY_RIDER"),
        ("▁HA Y ▁RI DER", "@HEY_RIDER"),
        ("▁HA Y ▁RIGHT ER", "@HEY_RIDER"),
    ]
    existing = set(lines)
    for toks_str, lbl in extra_helone:
        if all(t in tokens for t in toks_str.split()):
            cand = f"{toks_str} {lbl}"
            if cand not in existing:
                lines.append(cand)
                existing.add(cand)

with open(keywords_path, "w", encoding="utf-8", newline="\n") as f:
    for line in lines:
        f.write(line + "\n")

mode = "tokens.txt subword DP fallback (sentencepiece not installed)" if used_fallback_dp else "SentencePiece BPE"
print(f"[download_models] Generated {keywords_path} using {mode}:")
for line in lines:
    print(f"  {line}")
PYEOF
}

export_stt_bpe_vocab_and_hotwords() {
    local stt_dir="$1"
    local tokens_path="${stt_dir}/tokens.txt"
    local bpe_model_path="${stt_dir}/bpe.model"
    local bpe_vocab_path="${stt_dir}/bpe.vocab"
    local hotwords_path="${stt_dir}/hotwords.txt"

    if ! command -v python3 >/dev/null 2>&1; then
        warn "python3 is not available; writing raw hotwords.txt without bpe.vocab export."
        printf 'BitChord\nMochy\nMochi\nGoogle Maps\n' > "${hotwords_path}"
        return 0
    fi

    python3 - "${tokens_path}" "${bpe_model_path}" "${bpe_vocab_path}" "${hotwords_path}" <<'PYEOF'
import os
import struct
import sys

tokens_path, bpe_model_path, bpe_vocab_path, hotwords_path = sys.argv[1:5]
hotwords = ["BitChord", "Mochy", "Mochi", "Google Maps"]

def read_varint(buf: bytes, pos: int):
    result = 0
    shift = 0
    while True:
        b = buf[pos]
        pos += 1
        result |= (b & 0x7F) << shift
        if not (b & 0x80):
            return result, pos
        shift += 7

def parse_sentencepiece(chunk: bytes):
    pos = 0
    piece = ""
    score = 0.0
    while pos < len(chunk):
        tag, pos = read_varint(chunk, pos)
        field_num = tag >> 3
        wire_type = tag & 0x07
        if wire_type == 0:
            _, pos = read_varint(chunk, pos)
        elif wire_type == 1:
            pos += 8
        elif wire_type == 2:
            length, pos = read_varint(chunk, pos)
            val = chunk[pos:pos + length]
            pos += length
            if field_num == 1:
                piece = val.decode("utf-8")
        elif wire_type == 5:
            val = chunk[pos:pos + 4]
            pos += 4
            if field_num == 2:
                score = struct.unpack("<f", val)[0]
        else:
            raise ValueError(f"Unsupported protobuf wire type: {wire_type}")
    return piece, score

def export_vocab_from_bpe_model(model_path: str, vocab_path: str):
    try:
        import sentencepiece as spm
        sp = spm.SentencePieceProcessor(model_file=model_path)
        entries = [(sp.id_to_piece(i), sp.get_score(i)) for i in range(sp.get_piece_size())]
    except ImportError:
        with open(model_path, "rb") as f:
            data = f.read()
        pos = 0
        entries = []
        while pos < len(data):
            tag, pos = read_varint(data, pos)
            field_num = tag >> 3
            wire_type = tag & 0x07
            if wire_type == 0:
                _, pos = read_varint(data, pos)
            elif wire_type == 1:
                pos += 8
            elif wire_type == 2:
                length, pos = read_varint(data, pos)
                chunk = data[pos:pos + length]
                pos += length
                if field_num == 1:
                    piece, score = parse_sentencepiece(chunk)
                    if piece:
                        entries.append((piece, score))
            elif wire_type == 5:
                pos += 4
            else:
                raise ValueError(f"Unsupported protobuf wire type: {wire_type}")

    with open(vocab_path, "w", encoding="utf-8", newline="\n") as f:
        for piece, score in entries:
            if piece and not any(ch.isspace() for ch in piece):
                f.write(f"{piece} {score}\n")
    return len(entries)

if os.path.isfile(bpe_model_path) and not os.path.isfile(bpe_vocab_path):
    count = export_vocab_from_bpe_model(bpe_model_path, bpe_vocab_path)
    print(f"[download_models] Exported {count} entries to {bpe_vocab_path}")

has_upper = False
has_lower = False
with open(tokens_path, "r", encoding="utf-8") as f:
    for raw_line in f:
        parts = raw_line.strip().split()
        if not parts:
            continue
        tok = parts[0]
        if not (tok.startswith("<") and tok.endswith(">")):
            for ch in tok:
                if ch.isalpha():
                    if ch.isupper():
                        has_upper = True
                    elif ch.islower():
                        has_lower = True

def adapt_case(word: str) -> str:
    if has_upper and not has_lower:
        return word.upper()
    if has_lower and not has_upper:
        return word.lower()
    return word

adapted_hotwords = [adapt_case(w) for w in hotwords]
with open(hotwords_path, "w", encoding="utf-8", newline="\n") as f:
    for w in adapted_hotwords:
        f.write(w + "\n")

print(f"[download_models] Wrote {hotwords_path} (from {hotwords}):")
for w in adapted_hotwords:
    print(f"  {w}")
PYEOF
}

main() {
    local kws_archive="${WORK_DIR}/kws.tar.bz2"
    local stt_archive="${WORK_DIR}/stt.tar.bz2"
    local kws_extract="${WORK_DIR}/kws_extract"
    local stt_extract="${WORK_DIR}/stt_extract"

    mkdir -p "${kws_extract}" "${stt_extract}"

    log "Downloading Sherpa-ONNX KWS model..."
    download_file "${KWS_URL}" "${kws_archive}"
    tar -xjf "${kws_archive}" -C "${kws_extract}"
    install_transducer_assets "${kws_extract}" "${KWS_DIR}"
    generate_kws_keywords "${KWS_DIR}"

    log "Downloading Sherpa-ONNX Whisper base.en (int8) STT model..."
    download_file "${STT_URL}" "${stt_archive}"
    tar -xjf "${stt_archive}" -C "${stt_extract}"
    install_whisper_assets "${stt_extract}" "${STT_DIR}"

    local parakeet_archive="${WORK_DIR}/parakeet.tar.bz2"
    local parakeet_extract="${WORK_DIR}/parakeet_extract"
    mkdir -p "${parakeet_extract}" "${PARAKEET_DIR}"
    log "Downloading Sherpa-ONNX Parakeet TDT-CTC 110M (int8) model..."
    download_file "${PARAKEET_URL}" "${parakeet_archive}"
    tar -xjf "${parakeet_archive}" -C "${parakeet_extract}"
    cp -f "$(find "${parakeet_extract}" -name "model.int8.onnx" | head -n 1)" "${PARAKEET_DIR}/model.int8.onnx"
    cp -f "$(find "${parakeet_extract}" -name "tokens.txt" | head -n 1)" "${PARAKEET_DIR}/tokens.txt"

    log "Model installation complete."
    log "KWS assets: ${KWS_DIR}"
    log "STT assets: ${STT_DIR}"
    log "Parakeet assets: ${PARAKEET_DIR}"
}

main "$@"
