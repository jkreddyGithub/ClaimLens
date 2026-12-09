"""python -m claimlens_api — serve the ClaimLens API."""

import os

import uvicorn


def main() -> None:
    uvicorn.run(
        "claimlens_api.app:create_app",
        factory=True,
        host=os.environ.get("HOST", "0.0.0.0"),
        port=int(os.environ.get("PORT", "8000")),
    )


if __name__ == "__main__":
    main()
