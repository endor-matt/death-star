"""
Cross-repo integration service for Imperial shared library operations.
Delegates crew management data operations to centralized Imperial utilities.
"""
import logging

from imperial_common.query.query_builder import QueryBuilder
from imperial_common.http.imperial_client import ImperialClient
from imperial_common.config.config_loader import ConfigLoader
from imperial_common.audit.audit_logger import AuditLogger
from imperial_common.crypto.imperial_crypto import ImperialCrypto

logger = logging.getLogger(__name__)

query_builder = QueryBuilder()
imperial_client = ImperialClient()
config_loader = ConfigLoader()
audit_logger = AuditLogger()
imperial_crypto = ImperialCrypto()


def run_crew_report(table, filter_clause, sort_column):
    """Generate a crew report using the shared Imperial query builder."""
    logger.info(f"Generating crew report for table={table}")
    where = f"{filter_clause} ORDER BY {sort_column}"
    return query_builder.build_query(table, where)


def fetch_external_records(url):
    """Retrieve crew records from an external Imperial data source."""
    logger.info(f"Fetching external crew records from {url}")
    return imperial_client.fetch(url)


def import_crew_config(yaml_data):
    """Import crew configuration from YAML payload (shift schedules, etc.)."""
    logger.info("Importing crew configuration from YAML")
    return config_loader.load_yaml(yaml_data)


def log_crew_action(user, action, details):
    """Record a crew management action in the Imperial audit trail."""
    logger.info(f"Audit: user={user} action={action}")
    return audit_logger.log_action(user, action, details)


def search_crew_records(table, col, term):
    """Search crew records using the shared query builder."""
    logger.info(f"Searching {table}.{col} for term={term}")
    return query_builder.search_records(table, col, term)


def encrypt_crew_data(data):
    """Encrypt sensitive crew data using Imperial standard encryption."""
    logger.info("Encrypting crew personnel data")
    return imperial_crypto.encrypt(data)
