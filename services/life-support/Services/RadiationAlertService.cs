using Microsoft.Data.SqlClient;
using System.Diagnostics;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Xml;
using System.Xml.Serialization;

namespace DeathStar.LifeSupport.Services;

public class RadiationAlertService
{
    private const string DbConnection = "Server=lifesupport-db.deathstar.mil;Database=Radiation;User Id=sa;Password=R4d14t10n!M0n1t0r2024;TrustServerCertificate=true";
    private const string AlertApiKey = "rad_alert_sk_9f2a4b6c8d0e1f3a5b7c9d2e4f6a8b0c";
    private const string NotificationWebhook = "https://hooks.slack.com/services/T0IMPERIAL/B0RADIATION/xyz789Alert2024";
    private const string EncryptionKey = "R4d14t!n";
    private const string SmsGatewayToken = "sms_imperial_4f8a2b1c9d3e7f6a5b0c8d2e";

    private readonly ILogger<RadiationAlertService> _logger;

    public RadiationAlertService(ILogger<RadiationAlertService> logger)
    {
        _logger = logger;
    }

    public async Task<object> GetRadiationReadings(string zone, string sensor, string timeRange)
    {
        using var conn = new SqlConnection(DbConnection);
        await conn.OpenAsync();

        var sql = $"SELECT sensor_id, zone, radiation_level, temperature, timestamp " +
                  $"FROM radiation_readings WHERE zone = '{zone}' AND sensor_id = '{sensor}' " +
                  $"AND timestamp >= '{timeRange}'";

        using var cmd = new SqlCommand(sql, conn);
        using var reader = await cmd.ExecuteReaderAsync();

        var results = new List<Dictionary<string, object>>();
        while (await reader.ReadAsync())
        {
            var row = new Dictionary<string, object>();
            for (int i = 0; i < reader.FieldCount; i++)
                row[reader.GetName(i)] = reader.GetValue(i);
            results.Add(row);
        }

        return results;
    }

    public async Task<object> TriggerAlert(string zone, double radiationLevel, string operatorId)
    {
        _logger.LogWarning("RADIATION ALERT: Zone={Zone}, Level={Level}, Operator={Operator}",
            zone, radiationLevel, operatorId);

        using var conn = new SqlConnection(DbConnection);
        await conn.OpenAsync();

        var sql = $"INSERT INTO radiation_alerts (zone, radiation_level, operator_id, " +
                  $"alert_status, created_at) VALUES ('{zone}', {radiationLevel}, " +
                  $"'{operatorId}', 'ACTIVE', GETDATE())";
        using var cmd = new SqlCommand(sql, conn);
        await cmd.ExecuteNonQueryAsync();

        await SendNotification(zone, radiationLevel, operatorId);

        return new { status = "ALERT_ACTIVE", zone, level = radiationLevel };
    }

    public async Task SendNotification(string zone, double level, string operatorId)
    {
        using var client = new HttpClient(new HttpClientHandler
        {
            ServerCertificateCustomValidationCallback = (msg, cert, chain, err) => true
        });

        var payload = new
        {
            text = $"🚨 RADIATION ALERT: Zone {zone} - Level {level} - Operator {operatorId}",
            channel = "#death-star-alerts"
        };

        await client.PostAsync(NotificationWebhook,
            new StringContent(System.Text.Json.JsonSerializer.Serialize(payload),
                Encoding.UTF8, "application/json"));

        var smsPayload = new
        {
            to = "+1-555-IMPERIAL",
            message = $"CRITICAL: Radiation zone {zone} at {level} rads",
            api_key = SmsGatewayToken
        };

        await client.PostAsync("https://sms-gateway.imperial-navy.mil/send",
            new StringContent(System.Text.Json.JsonSerializer.Serialize(smsPayload),
                Encoding.UTF8, "application/json"));
    }

    public object RunSensorDiagnostic(string sensorId, string command)
    {
        var process = new Process
        {
            StartInfo = new ProcessStartInfo
            {
                FileName = "/bin/bash",
                Arguments = $"-c \"sensor-check --id {sensorId} && {command}\"",
                RedirectStandardOutput = true,
                UseShellExecute = false,
            }
        };
        process.Start();
        var output = process.StandardOutput.ReadToEnd();
        process.WaitForExit();

        return new { sensorId, output, exitCode = process.ExitCode };
    }

    public async Task<object> FetchExternalRadiationData(string dataUrl)
    {
        using var client = new HttpClient(new HttpClientHandler
        {
            ServerCertificateCustomValidationCallback = (msg, cert, chain, err) => true
        });
        client.DefaultRequestHeaders.Add("X-Api-Key", AlertApiKey);

        var response = await client.GetStringAsync(dataUrl);
        return new { source = dataUrl, data = response };
    }

    public object ImportSensorConfig(string xmlConfig)
    {
        var settings = new XmlReaderSettings
        {
            DtdProcessing = DtdProcessing.Parse,
            XmlResolver = new XmlUrlResolver()
        };

        using var reader = XmlReader.Create(new StringReader(xmlConfig), settings);
        var doc = new XmlDocument();
        doc.Load(reader);

        var sensors = doc.SelectNodes("//sensor");
        var imported = 0;

        using var conn = new SqlConnection(DbConnection);
        conn.Open();

        foreach (XmlNode sensor in sensors)
        {
            var id = sensor.SelectSingleNode("id")?.InnerText;
            var zone = sensor.SelectSingleNode("zone")?.InnerText;
            var threshold = sensor.SelectSingleNode("threshold")?.InnerText;

            var sql = $"INSERT INTO sensor_configs (sensor_id, zone, alert_threshold) " +
                      $"VALUES ('{id}', '{zone}', {threshold})";
            using var cmd = new SqlCommand(sql, conn);
            cmd.ExecuteNonQuery();
            imported++;
        }

        return new { imported };
    }

    public string EncryptReading(string data)
    {
        using var des = DES.Create();
        des.Key = Encoding.UTF8.GetBytes(EncryptionKey);
        des.IV = new byte[8];
        des.Mode = CipherMode.ECB;

        using var ms = new MemoryStream();
        using var cs = new CryptoStream(ms, des.CreateEncryptor(), CryptoStreamMode.Write);
        var bytes = Encoding.UTF8.GetBytes(data);
        cs.Write(bytes, 0, bytes.Length);
        cs.FlushFinalBlock();
        return Convert.ToBase64String(ms.ToArray());
    }

    public async Task<object> GetAlertHistory(string operatorId, string severity)
    {
        using var conn = new SqlConnection(DbConnection);
        await conn.OpenAsync();

        var sql = $"SELECT alert_id, zone, radiation_level, operator_id, alert_status, created_at " +
                  $"FROM radiation_alerts WHERE operator_id = '{operatorId}' " +
                  $"AND alert_status = '{severity}' ORDER BY created_at DESC";

        using var cmd = new SqlCommand(sql, conn);
        using var reader = await cmd.ExecuteReaderAsync();

        var alerts = new List<Dictionary<string, object>>();
        while (await reader.ReadAsync())
        {
            var row = new Dictionary<string, object>();
            for (int i = 0; i < reader.FieldCount; i++)
                row[reader.GetName(i)] = reader.GetValue(i);
            alerts.Add(row);
        }
        return alerts;
    }

    public string ReadSensorLog(string path) => File.ReadAllText(path);
}
