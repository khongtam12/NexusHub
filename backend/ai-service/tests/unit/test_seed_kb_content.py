"""Sanity checks for the 3 M2 demo KB documents (seed_data/kb/*.md).

Parses the YAML frontmatter and checks it satisfies KBDocument
(schema-v0.1.md §5.1) invariants: valid authority_level/visibility enum
values, effective_from present, owner_id null (v0.1 always tenant-level
public per §5.1), and that use cases #1-3 (scope-v0.1.md §3.1) each have a
document backing them.
"""

from pathlib import Path

import yaml

_KB_DIR = Path(__file__).resolve().parents[2] / "seed_data" / "kb"
_VALID_AUTHORITY_LEVELS = {
    "OFFICIAL_POLICY",
    "PRODUCT_DOC",
    "FAQ",
    "AGENT_TRANSCRIPT",
    "EXTERNAL_CONTRIBUTED",
}


def _load_frontmatter(path: Path) -> dict:
    text = path.read_text(encoding="utf-8")
    assert text.startswith("---\n"), f"{path.name} missing frontmatter delimiter"
    _, frontmatter, _body = text.split("---\n", 2)
    return yaml.safe_load(frontmatter)


def test_kb_dir_has_exactly_the_3_v01_documents():
    files = sorted(p.name for p in _KB_DIR.glob("*.md"))
    assert files == ["feature_guide.md", "policy.md", "pricing.md"]


def test_every_kb_document_frontmatter_is_valid():
    for path in _KB_DIR.glob("*.md"):
        meta = _load_frontmatter(path)
        assert meta["authority_level"] in _VALID_AUTHORITY_LEVELS, path.name
        assert meta["visibility"] == "PUBLIC", path.name
        assert meta["owner_id"] is None, path.name  # v0.1: always null, schema §5.1
        assert meta["effective_from"], path.name
        assert meta["title"], path.name


def test_every_kb_document_has_a_non_empty_body():
    for path in _KB_DIR.glob("*.md"):
        _, _frontmatter, body = path.read_text(encoding="utf-8").split("---\n", 2)
        assert len(body.strip()) > 200, f"{path.name} body looks too short"
