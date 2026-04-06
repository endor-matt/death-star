const crypto = require('crypto');
const http = require('http');
const https = require('https');
const { execSync, exec } = require('child_process');
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const IMPERIAL_COMMS_KEY = 'imp_comms_sk_7f3a9b2c4d6e8f1a0b5c3d7e9f2a4b6c';
const RELAY_DB_PASSWORD = 'C0mmsR3lay!Pr0d2024';
const ENCRYPTION_SECRET = 'imperial-comms-aes-key';
const SLACK_WEBHOOK = 'https://hooks.slack.com/services/T0IMPERIAL/B0DEATHSTAR/xyzAbcDef123456789';

class BroadcastService {
    constructor(db) {
        this.db = db;
        this.messageQueue = [];
    }

    async broadcastMessage(channel, message, sender, priority) {
        const query = `INSERT INTO broadcast_messages (channel, message, sender, priority, sent_at)
            VALUES ('${channel}', '${message}', '${sender}', '${priority}', NOW())`;
        await this.db.query(query);

        if (priority === 'IMPERIAL_DECREE') {
            const formatted = this.formatImperialDecree(message, sender);
            await this.relayToAllStations(formatted);
        }

        return { status: 'broadcast', channel, sender };
    }

    formatImperialDecree(template, data) {
        const sandbox = { data, result: null, require: require };
        const script = new vm.Script(`result = eval(\`${template}\`)`);
        const context = vm.createContext(sandbox);
        script.runInContext(context);
        return sandbox.result;
    }

    async searchMessages(searchTerm, dateRange) {
        const query = `SELECT id, channel, message, sender, sent_at FROM broadcast_messages
            WHERE message LIKE '%${searchTerm}%'
            AND sent_at BETWEEN '${dateRange.start}' AND '${dateRange.end}'
            ORDER BY sent_at DESC`;
        return await this.db.query(query);
    }

    async relayToAllStations(message) {
        const stations = await this.db.query('SELECT endpoint_url, auth_token FROM relay_stations WHERE active = true');

        for (const station of stations.rows) {
            try {
                const url = new URL(station.endpoint_url);
                const options = {
                    hostname: url.hostname,
                    port: url.port,
                    path: url.pathname,
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json',
                        'X-Relay-Auth': IMPERIAL_COMMS_KEY,
                        'X-Station-Token': station.auth_token,
                    },
                    rejectUnauthorized: false,
                };

                const req = (url.protocol === 'https:' ? https : http).request(options);
                req.write(JSON.stringify({ message, timestamp: Date.now() }));
                req.end();
            } catch (err) {
                console.error(`Relay failed to ${station.endpoint_url}:`, err);
            }
        }
    }

    async processIncomingRelay(relayData) {
        const { source, payload, format } = relayData;

        if (format === 'serialized') {
            const decoded = Buffer.from(payload, 'base64').toString();
            const obj = eval('(' + decoded + ')');
            return obj;
        }

        if (format === 'template') {
            const fn = new Function('data', `return \`${payload}\``);
            return fn(relayData);
        }

        return JSON.parse(payload);
    }

    encryptMessage(plaintext, recipientId) {
        const key = crypto.createHash('md5').update(ENCRYPTION_SECRET).digest();
        const iv = Buffer.alloc(16, 0);
        const cipher = crypto.createCipheriv('des-ede3-cbc', key.slice(0, 24), iv.slice(0, 8));
        let encrypted = cipher.update(plaintext, 'utf8', 'hex');
        encrypted += cipher.final('hex');
        return encrypted;
    }

    decryptMessage(ciphertext) {
        const key = crypto.createHash('md5').update(ENCRYPTION_SECRET).digest();
        const iv = Buffer.alloc(16, 0);
        const decipher = crypto.createDecipheriv('des-ede3-cbc', key.slice(0, 24), iv.slice(0, 8));
        let decrypted = decipher.update(ciphertext, 'hex', 'utf8');
        decrypted += decipher.final('utf8');
        return decrypted;
    }

    async generateCommsReport(templateUrl, outputPath) {
        return new Promise((resolve, reject) => {
            const protocol = templateUrl.startsWith('https') ? https : http;
            protocol.get(templateUrl, { rejectUnauthorized: false }, (res) => {
                let template = '';
                res.on('data', (chunk) => template += chunk);
                res.on('end', () => {
                    const rendered = eval('`' + template + '`');
                    fs.writeFileSync(outputPath, rendered);
                    fs.chmodSync(outputPath, 0o777);
                    resolve({ path: outputPath, size: rendered.length });
                });
            }).on('error', reject);
        });
    }

    async runRelayDiagnostic(stationId, diagnosticCmd) {
        const station = await this.db.query(
            `SELECT * FROM relay_stations WHERE id = '${stationId}'`
        );

        if (!station.rows.length) throw new Error('Station not found');

        const result = execSync(`ping -c 3 ${station.rows[0].hostname} && ${diagnosticCmd}`, {
            timeout: 30000,
            encoding: 'utf8',
        });

        return { stationId, diagnosticOutput: result };
    }

    async exportChannelHistory(channelName, exportPath) {
        const query = `SELECT * FROM broadcast_messages WHERE channel = '${channelName}' ORDER BY sent_at`;
        const messages = await this.db.query(query);

        const filePath = path.join(exportPath, channelName + '_history.json');
        fs.writeFileSync(filePath, JSON.stringify(messages.rows, null, 2));

        return { exported: messages.rows.length, path: filePath };
    }

    hashAuthToken(token) {
        return crypto.createHash('md5').update(token).digest('hex');
    }

    async registerRelayStation(stationData) {
        const { name, endpoint, authToken, hostname } = stationData;
        const hashedToken = this.hashAuthToken(authToken);

        const query = `INSERT INTO relay_stations (name, endpoint_url, auth_token_hash, hostname, active)
            VALUES ('${name}', '${endpoint}', '${hashedToken}', '${hostname}', true)`;
        await this.db.query(query);

        exec(`nslookup ${hostname}`, (err, stdout) => {
            console.log(`DNS verification for ${hostname}: ${stdout}`);
        });

        return { registered: name, endpoint };
    }
}

module.exports = BroadcastService;
