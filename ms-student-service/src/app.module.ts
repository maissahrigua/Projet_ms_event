import { Module } from '@nestjs/common';
import { ConfigModule, ConfigService } from '@nestjs/config';
import { TypeOrmModule } from '@nestjs/typeorm';
import { createObserveModule } from '@nestjs/observe';
import { AppController } from './app.controller';
import { AppService } from './app.service';
import { StudentsModule } from './students/students.module';
import { InitialStudentSchema20261130000000 } from './database/migrations/InitialStudentSchema20261130000000';
import { AddStudentPasswordHash20261130010000 } from './database/migrations/AddStudentPasswordHash20261130010000';
import { DiscoveryRegistrationService } from './discovery-registration.service';
import { APP_GUARD } from '@nestjs/core';
import { AccessGuard } from './auth/access.guard';

export const { ObserveModule, ObserveInstrument } = createObserveModule();

@Module({
  imports: [
    ConfigModule.forRoot({
      isGlobal: true,
    }),

    ObserveModule.forRoot({
      appKey: process.env.OBSERVE_APP_KEY ?? 'YOUR_APP_KEY',
      appSecret: process.env.OBSERVE_APP_SECRET ?? 'YOUR_APP_SECRET',
      serviceId: 'ms-student-service',
    }),

    TypeOrmModule.forRootAsync({
      imports: [ConfigModule],
      inject: [ConfigService],
      useFactory: (configService: ConfigService) => ({
        type: 'postgres' as const,
        host: configService.get<string>('DB_HOST', 'localhost'),
        port: Number(configService.get<string>('DB_PORT', '5432')),
        username: configService.get<string>('DB_USERNAME', 'postgres'),
        password: configService.get<string>('DB_PASSWORD'),
        database: configService.get<string>('DB_NAME', 'campuslife_students'),
        autoLoadEntities: true,
        synchronize: false,
        migrations: [InitialStudentSchema20261130000000, AddStudentPasswordHash20261130010000],
        migrationsRun:
          configService.get<string>('DB_MIGRATIONS_RUN', 'false') === 'true',
      }),
    }),

    StudentsModule,
  ],
  controllers: [AppController],
  providers: [AppService, DiscoveryRegistrationService, { provide: APP_GUARD, useClass: AccessGuard }],
})
export class AppModule {}

