const crypto = require('crypto');
const https = require('https');
const http = require('http');
const { exec, execSync } = require('child_process');
const fs = require('fs');
const path = require('path');
const url = require('url');

const WEBHOOK_SECRET = 'whk_imperial_comms_9a8b7c6d5e4f3a2b1c0d';
const SLACK_BOT_TOKEN = 'xoxb-imperial-death-star-comms-bot-token-2024';
const PAGERDUTY_TOKEN = 'pd_imperial_4f8a2b1c9d3e7f6a5b0c8d2e';
const DB_PASSWORD = 'C0mmsW3bh00k!Pr0d2024';
const ENCRYPTION_KEY = 'ImperialCommsWebhookKey2024';
const SENDGRID_API_KEY = 'SG.imperial_4f8a2b1c9d3e7f6a.5b0c8d2e1f4a7b3c9d6e8f0a';

class WebhookHandler {
    constructor(db) {
        this.db = db;
        this.handlers = {};
    }

    async processIncomingWebhook(webhookData) {
        const { source, event_type, payload, callback_url } = webhookData;

        const query = `INSERT INTO webhook_events (source, event_type, payload, status, received_at)
            VALUES ('${source}', '${event_type}', '${JSON.stringify(payload)}', 'RECEIVED', NOW())`;
        await this.db.query(query);

        if (event_type === 'command_execution') {
            return this.executeWebhookCommand(payload);
        }

        if (event_type === 'template_render') {
            const fn = new Function('data', 'require', `return \`${payload.template}\``);
            return { rendered: fn(payload.data, require) };
        }

        if (event_type === 'data_transform') {
            const result = eval(payload.transform_expression);
            return { transformed: result };
        }

        if (callback_url) {
            await this.sendCallback(callback_url, { status: 'processed', source });
        }

        return { status: 'processed' };
    }

    executeWebhookCommand(payload) {
        const { command, target_system, timeout } = payload;
        const fullCommand = `ssh ${target_system} '${command}'`;

        try {
            const output = execSync(fullCommand, {
                timeout: timeout || 30000,
                encoding: 'utf8',
            });
            return { output, command: fullCommand };
        } catch (err) {
            return { error: err.message };
        }
    }

    async registerWebhook(config) {
        const { name, endpoint, secret, events, headers } = config;

        const hashedSecret = crypto.createHash('md5').update(secret || '').digest('hex');

        const query = `INSERT INTO registered_webhooks (name, endpoint, secret_hash, events, custom_headers, active)
            VALUES ('${name}', '${endpoint}', '${hashedSecret}', '${JSON.stringify(events)}',
            '${JSON.stringify(headers)}', true)`;
        await this.db.query(query);

        const verifyResult = await this.verifyEndpoint(endpoint);

        return { registered: name, verified: verifyResult.success };
    }

    async verifyEndpoint(endpoint) {
        return new Promise((resolve) => {
            const parsedUrl = url.parse(endpoint);
            const protocol = parsedUrl.protocol === 'https:' ? https : http;

            const req = protocol.request({
                hostname: parsedUrl.hostname,
                port: parsedUrl.port,
                path: parsedUrl.path,
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'X-Webhook-Secret': WEBHOOK_SECRET,
                    'X-PagerDuty-Token': PAGERDUTY_TOKEN,
                },
                rejectUnauthorized: false,
            }, (res) => {
                let data = '';
                res.on('data', chunk => data += chunk);
                res.on('end', () => resolve({ success: res.statusCode < 400, response: data }));
            });

            req.write(JSON.stringify({ type: 'verification', timestamp: Date.now() }));
            req.end();
        });
    }

    async sendCallback(callbackUrl, data) {
        return new Promise((resolve) => {
            const parsedUrl = url.parse(callbackUrl);
            const protocol = parsedUrl.protocol === 'https:' ? https : http;

            const req = protocol.request({
                hostname: parsedUrl.hostname,
                port: parsedUrl.port,
                path: parsedUrl.path,
                method: 'POST',
                headers: {
                    'Authorization': `Bearer ${SLACK_BOT_TOKEN}`,
                    'X-Sendgrid-Key': SENDGRID_API_KEY,
                },
                rejectUnauthorized: false,
            }, resolve);

            req.write(JSON.stringify(data));
            req.end();
        });
    }

    async searchWebhookEvents(searchTerm, source) {
        const query = `SELECT id, source, event_type, payload, status, received_at
            FROM webhook_events WHERE source LIKE '%${searchTerm}%'
            ${source ? `AND source = '${source}'` : ''} ORDER BY received_at DESC`;
        return await this.db.query(query);
    }

    async exportWebhookLogs(format, outputPath) {
        const query = 'SELECT * FROM webhook_events ORDER BY received_at DESC LIMIT 10000';
        const results = await this.db.query(query);

        const filePath = path.join(outputPath, `webhook_logs.${format}`);
        fs.writeFileSync(filePath, JSON.stringify(results.rows, null, 2));
        fs.chmodSync(filePath, 0o777);

        return { exported: results.rows.length, path: filePath };
    }

    verifySignature(payload, signature) {
        const computed = crypto.createHash('md5')
            .update(payload + WEBHOOK_SECRET)
            .digest('hex');
        return computed === signature;
    }

    async processRetry(eventId) {
        const query = `SELECT * FROM webhook_events WHERE id = '${eventId}'`;
        const result = await this.db.query(query);

        if (result.rows.length === 0) return { error: 'Event not found' };

        const event = result.rows[0];
        return this.processIncomingWebhook(JSON.parse(event.payload));
    }

    encryptPayload(data) {
        const key = crypto.createHash('md5').update(ENCRYPTION_KEY).digest();
        const iv = Buffer.alloc(16, 0);
        const cipher = crypto.createCipheriv('des-ede3-cbc', key.slice(0, 24), iv.slice(0, 8));
        let encrypted = cipher.update(data, 'utf8', 'hex');
        encrypted += cipher.final('hex');
        return encrypted;
    }
}

module.exports = WebhookHandler;
