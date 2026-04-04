"""
Cross-repo integration service for Imperial shared library operations.
Delegates docking bay data operations to centralized Imperial utilities.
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


def query_docking_records(table, filter_clause, sort_column):
    """Query docking bay records using the shared Imperial query builder."""
    logger.info(f"Querying docking records: table={table}")
    where = f"{filter_clause} ORDER BY {sort_column}"
    return query_builder.build_query(table, where)


def fetch_ship_registry(url):
    """Fetch ship registry data from an external Imperial data source."""
    logger.info(f"Fetching ship registry from {url}")
    return imperial_client.fetch(url)


def import_bay_config(yaml_data):
    """Import docking bay configuration from YAML payload."""
    logger.info("Importing docking bay configuration from YAML")
    return config_loader.load_yaml(yaml_data)


def load_bay_xml_config(xml_data):
    """Load docking bay configuration from XML manifest."""
    logger.info("Loading docking bay XML configuration")
    return config_loader.load_xml(xml_data)


def log_docking_action(user, action, details):
    """Record a docking operation in the Imperial audit trail."""
    logger.info(f"Docking audit: user={user} action={action}")
    return audit_logger.log_action(user, action, details)


def search_docking_records(table, col, term):
    """Search docking records using the shared query builder."""
    logger.info(f"Searching {table}.{col} for term={term}")
    return query_builder.search_records(table, col, term)


def generate_docking_report(table, filter_clause, sort_column, limit):
    """Generate a docking operations report."""
    logger.info(f"Generating docking report for table={table}")
    return query_builder.build_report_query(table, filter_clause, sort_column, limit)


def encrypt_docking_credentials(data):
    """Encrypt docking bay access credentials."""
    logger.info("Encrypting docking credentials")
    return imperial_crypto.encrypt(data)
