import { Injectable, Logger, OnApplicationShutdown, OnModuleInit } from '@nestjs/common';

@Injectable()
export class DiscoveryRegistrationService implements OnModuleInit, OnApplicationShutdown {
  private readonly logger = new Logger(DiscoveryRegistrationService.name);
  private timer?: NodeJS.Timeout;
  private readonly base = process.env.EUREKA_URL;
  private readonly appName = 'MS-STUDENT-SERVICE';
  private readonly instanceId = `ms-student-service:${process.env.HOSTNAME ?? 'student-service'}:${process.env.PORT ?? '3000'}`;

  async onModuleInit() {
    if (!this.base || process.env.EUREKA_ENABLED !== 'true') return;
    await this.register();
    this.timer = setInterval(() => void this.heartbeat(), 30_000);
  }

  private instance() {
    const host = process.env.EUREKA_INSTANCE_HOST ?? 'student-service';
    const port = Number(process.env.PORT ?? 3000);
    return { instance: {
      instanceId: this.instanceId, hostName: host, app: this.appName,
      ipAddr: host, status: 'UP', vipAddress: this.appName.toLowerCase(),
      port: { '$': port, '@enabled': 'true' }, securePort: { '$': 443, '@enabled': 'false' },
      dataCenterInfo: { '@class': 'com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo', name: 'MyOwn' },
    } };
  }

  private async register() {
    try {
      const result = await fetch(`${this.base!.replace(/\/$/, '')}/apps/${this.appName}`, {
        method: 'POST', headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify(this.instance()),
      });
      if (!result.ok && result.status !== 204) throw new Error(`Eureka returned ${result.status}`);
    } catch (error) { this.logger.warn(`Eureka registration unavailable: ${String(error)}`); }
  }

  private async heartbeat() {
    try {
      const result = await fetch(`${this.base!.replace(/\/$/, '')}/apps/${this.appName}/${encodeURIComponent(this.instanceId)}`, { method: 'PUT' });
      if (result.status === 404) await this.register();
      else if (!result.ok && result.status !== 200 && result.status !== 204) throw new Error(`Eureka returned ${result.status}`);
    } catch (error) { this.logger.warn(`Eureka heartbeat unavailable: ${String(error)}`); }
  }

  async onApplicationShutdown() {
    if (this.timer) clearInterval(this.timer);
    if (this.base && process.env.EUREKA_ENABLED === 'true') {
      try { await fetch(`${this.base.replace(/\/$/, '')}/apps/${this.appName}/${encodeURIComponent(this.instanceId)}`, { method: 'DELETE' }); }
      catch (error) { this.logger.warn(`Eureka deregistration unavailable: ${String(error)}`); }
    }
  }
}
