from __future__ import annotations

import ast
from pathlib import Path


APP_ROOT = Path(__file__).parents[2] / "app"


def _imports(path: Path) -> set[str]:
    tree = ast.parse(path.read_text(encoding="utf-8"), filename=str(path))
    names: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            names.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module:
            names.add(node.module)
    return names


def test_domain_does_not_depend_on_outer_layers():
    violations: list[str] = []
    for path in (APP_ROOT / "domain").rglob("*.py"):
        forbidden = sorted(
            name for name in _imports(path)
            if name == "app.api" or name.startswith("app.api.")
            or name == "app.application" or name.startswith("app.application.")
            or name == "app.infrastructure" or name.startswith("app.infrastructure.")
            or name == "app.schemas" or name.startswith("app.schemas.")
        )
        if forbidden:
            violations.append(f"{path.relative_to(APP_ROOT)}: {forbidden}")

    assert not violations, "Domain boundary violations:\n" + "\n".join(violations)


def test_application_pipeline_uses_ports_not_infrastructure():
    violations: list[str] = []
    for path in (APP_ROOT / "application" / "pipeline").rglob("*.py"):
        forbidden = sorted(
            name for name in _imports(path)
            if name == "app.infrastructure" or name.startswith("app.infrastructure.")
        )
        if forbidden:
            violations.append(f"{path.relative_to(APP_ROOT)}: {forbidden}")

    assert not violations, "Application pipeline bypasses ports:\n" + "\n".join(violations)


def test_legacy_schema_package_has_been_removed():
    schema_root = APP_ROOT / "schemas"
    python_files = list(schema_root.glob("*.py")) if schema_root.exists() else []
    assert not python_files, f"Remove legacy schema shims: {python_files}"


def test_api_routers_do_not_declare_pydantic_models():
    violations: list[str] = []
    for path in (APP_ROOT / "api" / "routers").glob("*.py"):
        tree = ast.parse(path.read_text(encoding="utf-8"), filename=str(path))
        for node in tree.body:
            if not isinstance(node, ast.ClassDef):
                continue
            base_names = {
                base.id for base in node.bases if isinstance(base, ast.Name)
            }
            if "BaseModel" in base_names:
                violations.append(f"{path.name}:{node.lineno}:{node.name}")

    assert not violations, "Move HTTP models to app.api.contracts:\n" + "\n".join(violations)
