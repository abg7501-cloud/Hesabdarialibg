#!/usr/bin/env python3
"""Prepare the Persian Piper ONNX model for sherpa-onnx Android."""

import argparse
import json
from pathlib import Path

import onnx


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", required=True)
    parser.add_argument("--config", required=True)
    parser.add_argument("--output-dir", required=True)
    args = parser.parse_args()

    model_path = Path(args.model)
    config_path = Path(args.config)
    output_dir = Path(args.output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)

    config = json.loads(config_path.read_text(encoding="utf-8"))
    token_map = config["phoneme_id_map"]
    with (output_dir / "tokens.txt").open("w", encoding="utf-8") as tokens:
        for symbol, ids in token_map.items():
            if symbol == "\n":
                continue
            token_id = ids[0] if isinstance(ids, list) else ids
            tokens.write(f"{symbol} {token_id}\n")

    graph = onnx.load(str(model_path))
    del graph.metadata_props[:]
    metadata = {
        "model_type": "vits",
        "comment": "piper",
        "language": "Persian",
        "voice": config.get("espeak", {}).get("voice", "fa"),
        "version": "1",
        "has_espeak": "1",
        "has_g2pw": "0",
        "n_speakers": str(config["num_speakers"]),
        "sample_rate": str(config["audio"]["sample_rate"]),
    }
    for key, value in metadata.items():
        prop = graph.metadata_props.add()
        prop.key = key
        prop.value = value

    onnx.save(graph, str(output_dir / model_path.name))
    print(f"Prepared {model_path.name} and tokens.txt in {output_dir}")


if __name__ == "__main__":
    main()
