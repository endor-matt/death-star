"""URL routing for docking bay operations."""
from django.urls import path
from docking.views import bay_views

urlpatterns = [
    path("ships", bay_views.ship_list, name="ship-list"),
    path("ships/<int:pk>", bay_views.ship_detail, name="ship-detail"),
    path("register-ship", bay_views.register_ship, name="register-ship"),
    path("permit", bay_views.issue_permit, name="issue-permit"),
    path("cargo-scan", bay_views.cargo_scan, name="cargo-scan"),
    path("cargo-upload", bay_views.cargo_upload, name="cargo-upload"),
    path("bay-status", bay_views.bay_status, name="bay-status"),
    path("import-registry", bay_views.import_registry, name="import-registry"),
    path("export", bay_views.export_permit, name="export-permit"),
    path("clearance-check", bay_views.clearance_check, name="clearance-check"),
    path("proxy", bay_views.proxy_request, name="proxy-request"),
]
