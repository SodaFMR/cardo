"""Intent / slot catalog, parsed from the Kotlin ``IntentCatalog`` source.

The Kotlin file is the single source of truth; nothing is duplicated here.
"""

import re
from dataclasses import dataclass
from pathlib import Path

CATALOG_KOTLIN = Path(
    "brain/src/main/kotlin/io/github/sodafmr/cardo/brain/schema/IntentCatalog.kt"
)


def find_repo_root(start: Path | None = None) -> Path:
    """Walk up from ``start`` (default: this file) to the dir holding settings.gradle.kts."""
    here = (start or Path(__file__)).resolve()
    for parent in (here, *here.parents):
        if (parent / "settings.gradle.kts").is_file():
            return parent
    raise FileNotFoundError(f"no settings.gradle.kts above {here}")


@dataclass(frozen=True)
class Catalog:
    intents: list[str]
    slot_types: list[str]
    slot_tags: list[str]


def _list_literal(source: str, name: str) -> list[str]:
    m = re.search(rf"val\s+{name}\s*:\s*List<String>\s*=\s*listOf\((.*?)\)", source, re.DOTALL)
    if m is None:
        raise ValueError(f"listOf literal for '{name}' not found in IntentCatalog.kt")
    return re.findall(r'"([^"]+)"', m.group(1))


def load_catalog(repo_root: Path) -> Catalog:
    source = (repo_root / CATALOG_KOTLIN).read_text(encoding="utf-8")
    intents = _list_literal(source, "ids")
    slot_types = _list_literal(source, "slotTypes")
    slot_tags = ["O"] + [f"{p}-{t}" for t in slot_types for p in ("B", "I")]
    return Catalog(intents=intents, slot_types=slot_types, slot_tags=slot_tags)
