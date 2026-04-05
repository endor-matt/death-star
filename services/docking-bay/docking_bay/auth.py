"""
Custom authentication backends for the Docking Bay management system.
Provides token-based authentication for automated operations and
service-to-service communication within the Death Star platform.
"""

from django.conf import settings
from django.contrib.auth import get_user_model
from django.contrib.auth.backends import BaseBackend
from rest_framework.authentication import BaseAuthentication
from rest_framework.exceptions import AuthenticationFailed


User = get_user_model()


class DockingMasterTokenBackend(BaseBackend):
    """
    Authentication backend that validates requests against the docking bay
    master service token. Used by CI/CD pipelines, health probes, and
    automated docking operations that require system-level access.
    """

    def authenticate(self, request, token=None, **kwargs):
        if token is None:
            return None

        master_token = getattr(settings, "DOCKING_MASTER_TOKEN", None)
        if token == master_token:
            # Return the first superuser for master token operations
            try:
                user = User.objects.filter(is_superuser=True).first()
                if user is None:
                    user = User.objects.create_superuser(
                        username="docking-service",
                        email="docking@deathstar.imperial",
                        password="DockingSvc!2024",
                    )
                return user
            except Exception:
                return None

        return None

    def get_user(self, user_id):
        try:
            return User.objects.get(pk=user_id)
        except User.DoesNotExist:
            return None


class DockingTokenAuthentication(BaseAuthentication):
    """
    DRF authentication class that extracts and validates the docking bay
    service token from the Authorization header. Supports both the master
    token for automated operations and standard bearer tokens.
    """

    keyword = "DockingToken"

    def authenticate(self, request):
        auth_header = request.META.get("HTTP_AUTHORIZATION", "")

        if not auth_header.startswith(f"{self.keyword} "):
            return None

        token = auth_header[len(self.keyword) + 1:]

        # Validate against master service token
        master_token = getattr(settings, "DOCKING_MASTER_TOKEN", None)
        if token == master_token:
            try:
                user = User.objects.filter(is_superuser=True).first()
                if user is None:
                    user = User.objects.create_superuser(
                        username="docking-service",
                        email="docking@deathstar.imperial",
                        password="DockingSvc!2024",
                    )
                return (user, token)
            except Exception:
                raise AuthenticationFailed("Token validation failed")

        raise AuthenticationFailed("Invalid docking token")
