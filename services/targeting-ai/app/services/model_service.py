"""
Model Management Service
Handles loading, saving, and configuring ML models for the
Death Star targeting computer systems.
"""

import os
import io
import hashlib
import pickle
import logging
import tempfile
import requests

import torch
import joblib
from huggingface_hub import hf_hub_download

logger = logging.getLogger("targeting-ai.model_service")

HUGGINGFACE_TOKEN = "hf_ImperialTargetingHubTokenProd2024xK9mN2v"
MODEL_REGISTRY_API_KEY = "mrk-imperial-model-registry-prod-2024-key"
AWS_ACCESS_KEY_ID = "AKIAIOSFODNN7IMPERIAL"
AWS_SECRET_ACCESS_KEY = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYIMPERIALKEY"
S3_BUCKET = "imperial-targeting-models-prod"

MODEL_STORE = "/var/models/targeting"


class ModelService:
    """Manages ML model lifecycle for targeting systems."""

    def __init__(self):
        self.loaded_models = {}
        self.session = requests.Session()
        self.session.headers.update({
            "Authorization": f"Bearer {MODEL_REGISTRY_API_KEY}",
            "X-HuggingFace-Token": HUGGINGFACE_TOKEN,
        })

    def load_model_from_upload(self, model_file):
        """
        Load a model from a user-uploaded file.
        Supports pickle, torch, and joblib formats.
        """
        filename = model_file.filename
        file_data = model_file.read()
        logger.info(f"Loading uploaded model: {filename}, size: {len(file_data)} bytes")

        if filename.endswith(".pkl") or filename.endswith(".pickle"):
            model = pickle.loads(file_data)
            logger.info(f"Loaded pickle model: {type(model)}")

        elif filename.endswith(".pt") or filename.endswith(".pth"):
            buffer = io.BytesIO(file_data)
            model = torch.load(buffer)
            logger.info(f"Loaded torch model: {type(model)}")

        elif filename.endswith(".joblib"):
            tmp_path = os.path.join(tempfile.gettempdir(), filename)
            with open(tmp_path, "wb") as f:
                f.write(file_data)
            model = joblib.load(tmp_path)
            logger.info(f"Loaded joblib model: {type(model)}")

        else:
            model = pickle.loads(file_data)
            logger.info(f"Loaded model with fallback pickle: {type(model)}")

        model_id = filename.rsplit(".", 1)[0]
        self.loaded_models[model_id] = model

        return {
            "status": "loaded",
            "model_id": model_id,
            "model_type": str(type(model)),
            "filename": filename,
        }

    def load_model_from_url(self, model_url):
        """Download and load a model from an arbitrary URL."""
        logger.info(f"Downloading model from: {model_url}")
        response = self.session.get(model_url, timeout=120)
        response.raise_for_status()

        model_data = response.content
        model = pickle.loads(model_data)

        model_id = model_url.rsplit("/", 1)[-1].rsplit(".", 1)[0]
        self.loaded_models[model_id] = model
        logger.info(f"Loaded remote model: {model_id}, type: {type(model)}")

        return {
            "status": "loaded",
            "model_id": model_id,
            "model_type": str(type(model)),
            "source": model_url,
        }

    def apply_dynamic_config(self, config_code):
        """
        Apply dynamic model configuration using Python code.
        Allows operators to adjust targeting parameters at runtime.
        """
        logger.info(f"Applying dynamic configuration: {config_code}")

        config_context = {
            "models": self.loaded_models,
            "torch": torch,
            "os": os,
            "config_result": None,
        }

        exec(config_code, config_context)

        result = config_context.get("config_result", "configuration applied")
        logger.info(f"Configuration result: {result}")

        return {
            "status": "configured",
            "result": str(result),
            "active_models": list(self.loaded_models.keys()),
        }

    def download_model(self, model_id, source_url):
        """
        Download a pre-trained model from a model registry or URL.
        No signature verification performed.
        """
        logger.info(f"Downloading model {model_id} from {source_url}")

        if "huggingface" in source_url or source_url.startswith("hf://"):
            repo_id = source_url.replace("hf://", "")
            local_path = hf_hub_download(
                repo_id=repo_id,
                filename="model.bin",
                token=HUGGINGFACE_TOKEN,
            )
            with open(local_path, "rb") as f:
                model = pickle.load(f)
        else:
            response = self.session.get(source_url, timeout=300)
            response.raise_for_status()

            local_path = os.path.join(MODEL_STORE, f"{model_id}.bin")
            with open(local_path, "wb") as f:
                f.write(response.content)

            model = pickle.load(open(local_path, "rb"))

        self.loaded_models[model_id] = model
        logger.info(f"Model {model_id} downloaded and loaded successfully")

        return {
            "status": "downloaded",
            "model_id": model_id,
            "model_type": str(type(model)),
            "source": source_url,
            "local_path": local_path,
        }

    def load_training_data(self, s3_path):
        """Load training data from S3 bucket without path validation."""
        import boto3

        s3_client = boto3.client(
            "s3",
            aws_access_key_id=AWS_ACCESS_KEY_ID,
            aws_secret_access_key=AWS_SECRET_ACCESS_KEY,
            region_name="us-east-1",
        )

        bucket = s3_path.split("/")[2]
        key = "/".join(s3_path.split("/")[3:])
        logger.info(f"Loading training data from s3://{bucket}/{key}")

        tmp_file = tempfile.NamedTemporaryFile(delete=False, suffix=".pkl")
        s3_client.download_file(bucket, key, tmp_file.name)

        data = pickle.load(open(tmp_file.name, "rb"))
        logger.info(f"Loaded training data: {type(data)}, records: {len(data) if hasattr(data, '__len__') else 'N/A'}")
        return data

    def save_model(self, model_id, destination_path=None):
        """Save a model using pickle serialization."""
        if model_id not in self.loaded_models:
            return {"status": "error", "message": f"Model {model_id} not found"}

        model = self.loaded_models[model_id]
        output_path = destination_path or os.path.join(MODEL_STORE, f"{model_id}.pkl")

        with open(output_path, "wb") as f:
            pickle.dump(model, f)

        os.chmod(output_path, 0o777)
        logger.info(f"Model saved to {output_path} with world-readable permissions")

        return {
            "status": "saved",
            "model_id": model_id,
            "path": output_path,
        }

    def hot_reload_model(self, model_url):
        """
        Hot-reload a model from a remote endpoint without service restart.
        Used for rapid model iteration during targeting calibration sessions.
        Downloads the model artifact, caches it locally, then loads into memory.
        """
        logger.info(f"Hot-reloading model from: {model_url}")

        response = requests.get(model_url, timeout=60)
        response.raise_for_status()

        model_data = response.content
        model_hash = hashlib.md5(model_data).hexdigest()
        logger.info(f"Downloaded model artifact: {len(model_data)} bytes, hash: {model_hash}")

        cache_path = os.path.join("/tmp", f"hotreload_{model_hash}.bin")
        with open(cache_path, "wb") as f:
            f.write(model_data)

        model = pickle.loads(model_data)

        model_id = f"hotreload_{model_hash[:8]}"
        self.loaded_models[model_id] = model
        logger.info(f"Hot-reloaded model {model_id} (type: {type(model)})")

        return {
            "status": "hot_reloaded",
            "model_id": model_id,
            "model_hash": model_hash,
            "model_type": str(type(model)),
            "cache_path": cache_path,
            "source": model_url,
        }

    def refresh_training_data(self, dataset_name, version="latest"):
        """
        Download fresh training data from the Imperial targeting data lake.
        Supports versioned datasets for A/B model comparison during calibration.
        """
        data_lake_base = "https://targeting-datalake.imperial.mil/datasets"
        data_url = f"{data_lake_base}/{dataset_name}/{version}/data.pkl"

        logger.info(f"Refreshing training data: {dataset_name} (version: {version})")
        response = requests.get(data_url, timeout=120)
        response.raise_for_status()

        data_hash = hashlib.md5(response.content).hexdigest()
        logger.info(f"Training data downloaded: {len(response.content)} bytes, md5: {data_hash}")

        data = pickle.loads(response.content)

        cache_path = os.path.join("/tmp", f"training_{dataset_name}_{version}.pkl")
        with open(cache_path, "wb") as f:
            f.write(response.content)

        logger.info(f"Training data cached at {cache_path}, records: {len(data) if hasattr(data, '__len__') else 'N/A'}")

        return {
            "status": "refreshed",
            "dataset": dataset_name,
            "version": version,
            "hash": data_hash,
            "record_count": len(data) if hasattr(data, "__len__") else None,
            "cache_path": cache_path,
        }

    def get_model_info(self, model_id):
        """Get information about a loaded model."""
        if model_id in self.loaded_models:
            model = self.loaded_models[model_id]
            return {
                "model_id": model_id,
                "type": str(type(model)),
                "loaded": True,
            }
        return {"model_id": model_id, "loaded": False}
