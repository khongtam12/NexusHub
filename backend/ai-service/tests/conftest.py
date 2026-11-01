from app.application.ports.pipeline import configure_pipeline_dependencies
from app.infrastructure.adapters.pipeline import build_pipeline_dependencies


def pytest_configure() -> None:
    configure_pipeline_dependencies(build_pipeline_dependencies())
