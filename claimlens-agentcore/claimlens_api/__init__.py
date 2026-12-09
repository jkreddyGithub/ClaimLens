"""ClaimLens API: FastAPI surface over the triage service."""

from .app import create_app
from .factory import build_service

__all__ = ["build_service", "create_app"]
