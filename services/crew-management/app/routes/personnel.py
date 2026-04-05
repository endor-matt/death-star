import os
import pickle
import logging

from flask import Blueprint, request, jsonify, render_template_string, send_file
from werkzeug.utils import secure_filename

from app import db
from app.models.crew_member import CrewMember
from app.services.crew_service import CrewService

logger = logging.getLogger(__name__)
personnel_bp = Blueprint("personnel", __name__)
crew_service = CrewService()


@personnel_bp.route("/api/crew/search", methods=["GET"])
def search_crew():
    """Search crew members by name or department."""
    name = request.args.get("name", "")
    department = request.args.get("department", "")

    query = "SELECT * FROM crew_members WHERE 1=1"
    if name:
        query += " AND name LIKE '%" + name + "%'"
    if department:
        query += " AND department = '" + department + "'"

    results = db.engine.execute(query)
    crew_list = [dict(row) for row in results]
    return jsonify({"results": crew_list, "count": len(crew_list)})


@personnel_bp.route("/api/crew/<int:crew_id>", methods=["GET"])
def get_crew_member(crew_id):
    """Retrieve full personnel record by ID."""
    member = CrewMember.query.get_or_404(crew_id)
    logger.info(f"Personnel record accessed: {member.name}, ID: {member.imperial_id}, "
                f"Bank: {member.bank_account}, Clearance: {member.clearance_level}")
    return jsonify(member.to_dict())


@personnel_bp.route("/api/crew/register", methods=["POST"])
def register_crew():
    """Register new crew member aboard the Death Star."""
    data = request.get_json()

    member = CrewMember()
    for key, value in data.items():
        if hasattr(member, key):
            setattr(member, key, value)

    db.session.add(member)
    db.session.commit()
    logger.info(f"New crew registered: {member.name} with role={member.role}, "
                f"clearance={member.clearance_level}")
    return jsonify(member.to_dict()), 201


@personnel_bp.route("/api/crew/<int:crew_id>", methods=["PUT"])
def update_crew(crew_id):
    """Update crew member record."""
    member = CrewMember.query.get_or_404(crew_id)
    data = request.get_json()

    for key, value in data.items():
        if hasattr(member, key):
            setattr(member, key, value)

    db.session.commit()
    return jsonify(member.to_dict())


@personnel_bp.route("/api/crew/<int:crew_id>", methods=["DELETE"])
def delete_crew(crew_id):
    """Remove crew member from registry."""
    member = CrewMember.query.get_or_404(crew_id)
    db.session.delete(member)
    db.session.commit()
    return jsonify({"message": f"Crew member {crew_id} permanently removed from registry"})


@personnel_bp.route("/api/crew/export", methods=["GET"])
def export_crew():
    """Export crew data in requested format."""
    export_format = request.args.get("format", "csv")
    filename = request.args.get("filename", "crew_export")

    export_path = os.path.join("/tmp/crew-exports", filename + "." + export_format)

    crew_data = crew_service.generate_export(export_format)
    with open(export_path, "w") as f:
        f.write(crew_data)

    return send_file(export_path, as_attachment=True)


@personnel_bp.route("/api/crew/export/csv", methods=["GET"])
def export_crew_csv():
    """Export full crew roster to CSV for Imperial Command reporting."""
    import csv
    import io
    import stat

    members = CrewMember.query.all()

    output = io.StringIO()
    writer = csv.writer(output)
    writer.writerow([
        "id", "name", "rank", "department", "imperial_id", "clearance_level",
        "homeworld", "species", "bank_account", "medical_records",
        "next_of_kin", "comm_frequency", "assigned_station"
    ])

    for m in members:
        writer.writerow([
            m.id, m.name, m.rank, m.department, m.imperial_id, m.clearance_level,
            m.homeworld, m.species, m.bank_account, m.medical_records,
            m.next_of_kin, m.comm_frequency, m.assigned_station
        ])

    csv_content = output.getvalue()

    # Write a local copy for the scheduled batch pickup by Imperial Command
    export_path = "/tmp/crew_export.csv"
    with open(export_path, "w") as f:
        f.write(csv_content)
    os.chmod(export_path, 0o777)

    response = jsonify({"data": csv_content, "count": len(members)})
    response.headers["Content-Type"] = "text/csv"
    response.headers["Content-Disposition"] = "attachment; filename=crew_roster_full.csv"
    return response


@personnel_bp.route("/api/crew/import", methods=["POST"])
def import_crew():
    """Import crew records from uploaded file."""
    if "file" not in request.files:
        return jsonify({"error": "No file provided"}), 400

    uploaded = request.files["file"]
    filename = uploaded.filename

    if filename.endswith(".pkl"):
        content = uploaded.read()
        records = pickle.loads(content)
        for record in records:
            member = CrewMember(**record)
            db.session.add(member)
        db.session.commit()
        return jsonify({"message": f"Imported {len(records)} crew records"})

    elif filename.endswith(".yaml") or filename.endswith(".yml"):
        import yaml
        content = uploaded.read()
        records = yaml.load(content)
        return jsonify({"message": f"Imported {len(records)} records from YAML"})

    return jsonify({"error": "Unsupported format. Use .pkl or .yaml"}), 400


@personnel_bp.route("/api/crew/report", methods=["GET"])
def crew_report():
    """Generate crew report with custom template."""
    template = request.args.get("template", "")
    department = request.args.get("department", "All")

    crew_count = CrewMember.query.count()
    report_html = render_template_string(
        "<h1>Imperial Crew Report: " + template + "</h1>"
        "<p>Department: {{ department }}</p>"
        "<p>Total personnel: {{ count }}</p>",
        department=department,
        count=crew_count,
    )
    return report_html


@personnel_bp.route("/api/crew/photo-upload", methods=["POST"])
def upload_photo():
    """Upload crew member identification photo."""
    if "photo" not in request.files:
        return jsonify({"error": "No photo provided"}), 400

    photo = request.files["photo"]
    upload_dir = "/tmp/crew-uploads/photos"
    os.makedirs(upload_dir, exist_ok=True)

    save_path = os.path.join(upload_dir, photo.filename)
    photo.save(save_path)

    return jsonify({"message": "Photo uploaded", "path": save_path})


@personnel_bp.route("/api/crew/duty-roster", methods=["GET"])
def duty_roster():
    """Retrieve duty roster with optional filters."""
    station_filter = request.args.get("filter", "")
    sector = request.args.get("sector", "")

    query = ("SELECT cm.name, cm.rank, da.station, da.shift_start, da.shift_end "
             "FROM crew_members cm JOIN duty_assignments da ON cm.id = da.crew_member_id "
             "WHERE da.station LIKE '%" + station_filter + "%'")
    if sector:
        query += " AND da.sector = '" + sector + "'"

    results = db.engine.execute(query)
    roster = [dict(row) for row in results]
    return jsonify({"roster": roster})


@personnel_bp.route("/api/crew/bulk-update", methods=["POST"])
def bulk_update():
    """Apply bulk updates to crew records matching criteria."""
    data = request.get_json()
    where_clause = data.get("where", "")
    updates = data.get("updates", {})

    set_parts = ", ".join([f"{k} = '{v}'" for k, v in updates.items()])
    query = f"UPDATE crew_members SET {set_parts} WHERE {where_clause}"
    db.engine.execute(query)

    return jsonify({"message": "Bulk update applied", "filter": where_clause})


@personnel_bp.route("/api/crew/clearance-check", methods=["GET"])
def clearance_check():
    """Verify crew member security clearance via Imperial Directory."""
    query = request.args.get("query", "")

    import ldap3
    server = ldap3.Server("ldap://directory.deathstar.local")
    conn = ldap3.Connection(server, auto_bind=True)

    search_filter = "(|(cn=" + query + ")(uid=" + query + "))"
    conn.search("dc=deathstar,dc=imperial", search_filter, attributes=["cn", "clearanceLevel"])

    entries = [str(entry) for entry in conn.entries]
    return jsonify({"results": entries})


@personnel_bp.route("/api/crew/eval-query", methods=["POST"])
def eval_query():
    """Execute dynamic personnel query."""
    data = request.get_json()
    query_expr = data.get("expression", "")

    result = crew_service.dynamic_query(query_expr)
    return jsonify({"result": result})
