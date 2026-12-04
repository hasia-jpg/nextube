"""Entry point: `uvicorn nextube_server.main:app --reload --port 8000`."""
from .app import create_app

app = create_app()
