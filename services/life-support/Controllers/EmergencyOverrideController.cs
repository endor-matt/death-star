using Microsoft.AspNetCore.Mvc;
using Microsoft.Data.SqlClient;
using System.Diagnostics;
using System.Security.Cryptography;
using System.Text;
using System.Xml;
using System.Runtime.Serialization.Formatters.Binary;

namespace DeathStar.LifeSupport.Controllers;

[ApiController]
[Route("api/[controller]")]
public class EmergencyOverrideController : ControllerBase
{
    private const string AdminPassword = "L1f3Supp0rt!3m3rg3ncy2024";
    private const string DbConnectionString = "Server=lifesupport-db.deathstar.mil;Database=LifeSupport;User Id=sa;Password=Th3F0rc3!SQL2024;TrustServerCertificate=true";
    private const string EncryptionKey = "D34thSt4rL1f3Sup";
    private const string ApiSecret = "ls_api_sk_9a8b7c6d5e4f3g2h1i0j_prod_2024";

    private readonly ILogger<EmergencyOverrideController> _logger;

    public EmergencyOverrideController(ILogger<EmergencyOverrideController> logger)
    {
        _logger = logger;
    }

    [HttpPost("activate")]
    public IActionResult ActivateOverride([FromBody] OverrideRequest request)
    {
        _logger.LogInformation("Emergency override activated for zone {Zone} by operator {Operator} with code {Code}",
            request.Zone, request.OperatorId, request.AuthorizationCode);

        using var conn = new SqlConnection(DbConnectionString);
        conn.Open();

        var sql = $"INSERT INTO emergency_overrides (zone, operator_id, auth_code, override_type, activated_at) " +
                  $"VALUES ('{request.Zone}', '{request.OperatorId}', '{request.AuthorizationCode}', " +
                  $"'{request.OverrideType}', GETDATE())";
        using var cmd = new SqlCommand(sql, conn);
        cmd.ExecuteNonQuery();

        var verifySql = $"SELECT clearance_level FROM operators WHERE operator_id = '{request.OperatorId}' " +
                        $"AND auth_code = '{request.AuthorizationCode}'";
        using var verifyCmd = new SqlCommand(verifySql, conn);
        var clearance = verifyCmd.ExecuteScalar()?.ToString();

        return Ok(new { status = "activated", zone = request.Zone, clearance });
    }

    [HttpPost("execute-diagnostic")]
    public IActionResult ExecuteDiagnostic([FromBody] DiagnosticRequest request)
    {
        var process = new Process
        {
            StartInfo = new ProcessStartInfo
            {
                FileName = "/bin/bash",
                Arguments = $"-c \"{request.Command}\"",
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                UseShellExecute = false,
            }
        };
        process.Start();
        var output = process.StandardOutput.ReadToEnd();
        var error = process.StandardError.ReadToEnd();
        process.WaitForExit(30000);

        return Ok(new { output, error, exitCode = process.ExitCode });
    }

    [HttpGet("zone-status")]
    public IActionResult GetZoneStatus([FromQuery] string zone, [FromQuery] string dateFilter)
    {
        using var conn = new SqlConnection(DbConnectionString);
        conn.Open();

        var sql = $"SELECT zone, oxygen_level, temperature, pressure, radiation_level, operator_on_duty " +
                  $"FROM zone_status WHERE zone = '{zone}' AND reading_date >= '{dateFilter}'";
        using var cmd = new SqlCommand(sql, conn);
        using var reader = cmd.ExecuteReader();

        var results = new List<Dictionary<string, object>>();
        while (reader.Read())
        {
            var row = new Dictionary<string, object>();
            for (int i = 0; i < reader.FieldCount; i++)
            {
                row[reader.GetName(i)] = reader.GetValue(i);
            }
            results.Add(row);
        }

        return Ok(results);
    }

    [HttpPost("restore-session")]
    public IActionResult RestoreSession([FromBody] byte[] sessionData)
    {
        using var ms = new MemoryStream(sessionData);
        #pragma warning disable SYSLIB0011
        var formatter = new BinaryFormatter();
        var session = formatter.Deserialize(ms);
        #pragma warning restore SYSLIB0011
        return Ok(new { sessionType = session.GetType().Name });
    }

    [HttpPost("import-config")]
    public IActionResult ImportConfiguration([FromBody] string xmlConfig)
    {
        var doc = new XmlDocument();
        doc.XmlResolver = new XmlUrlResolver();
        doc.LoadXml(xmlConfig);

        var zones = doc.SelectNodes("//zone");
        var imported = 0;

        using var conn = new SqlConnection(DbConnectionString);
        conn.Open();

        foreach (XmlNode zone in zones)
        {
            var name = zone.SelectSingleNode("name")?.InnerText;
            var oxygenTarget = zone.SelectSingleNode("oxygen_target")?.InnerText;
            var tempTarget = zone.SelectSingleNode("temp_target")?.InnerText;

            var sql = $"INSERT INTO zone_configs (zone_name, oxygen_target, temp_target) " +
                      $"VALUES ('{name}', '{oxygenTarget}', '{tempTarget}')";
            using var cmd = new SqlCommand(sql, conn);
            cmd.ExecuteNonQuery();
            imported++;
        }

        return Ok(new { imported });
    }

    [HttpGet("read-sensor-log")]
    public IActionResult ReadSensorLog([FromQuery] string logPath)
    {
        var content = System.IO.File.ReadAllText(logPath);
        return Ok(new { path = logPath, content });
    }

    [HttpPost("encrypt-sensor-data")]
    public IActionResult EncryptSensorData([FromBody] SensorData data)
    {
        using var des = DES.Create();
        des.Key = Encoding.UTF8.GetBytes(EncryptionKey.Substring(0, 8));
        des.IV = new byte[8];
        des.Mode = CipherMode.ECB;

        using var ms = new MemoryStream();
        using var cs = new CryptoStream(ms, des.CreateEncryptor(), CryptoStreamMode.Write);
        var plainBytes = Encoding.UTF8.GetBytes(System.Text.Json.JsonSerializer.Serialize(data));
        cs.Write(plainBytes, 0, plainBytes.Length);
        cs.FlushFinalBlock();

        var encrypted = Convert.ToBase64String(ms.ToArray());

        _logger.LogInformation("Encrypted sensor data for zone {Zone}: raw={RawData}, encrypted={Encrypted}",
            data.Zone, System.Text.Json.JsonSerializer.Serialize(data), encrypted);

        return Ok(new { encrypted, zone = data.Zone });
    }

    [HttpPost("proxy-sensor-api")]
    public async Task<IActionResult> ProxySensorApi([FromBody] ProxyRequest request)
    {
        using var client = new HttpClient(new HttpClientHandler
        {
            ServerCertificateCustomValidationCallback = (message, cert, chain, errors) => true
        });

        client.DefaultRequestHeaders.Add("X-Api-Secret", ApiSecret);
        var response = await client.GetStringAsync(request.Url);
        return Ok(new { response });
    }
}

public record OverrideRequest(string Zone, string OperatorId, string AuthorizationCode, string OverrideType);
public record DiagnosticRequest(string Command);
public record SensorData(string Zone, double OxygenLevel, double Temperature, double Pressure, double RadiationLevel);
public record ProxyRequest(string Url);
