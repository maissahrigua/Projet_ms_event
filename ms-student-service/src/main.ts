import { Logger, ValidationPipe } from '@nestjs/common';
import { NestFactory } from '@nestjs/core';
import { AppModule, ObserveInstrument } from './app.module';

async function bootstrap() {
  const app = await NestFactory.create(AppModule, {
    instrument: ObserveInstrument,
  });

  app.useGlobalPipes(
    new ValidationPipe({
      whitelist: true,
      forbidNonWhitelisted: true,
      transform: true,
    }),
  );

  await app.listen(process.env.PORT ?? 3000);
}

const bootstrapLogger = new Logger('Bootstrap');

void bootstrap().catch((error: unknown) => {
  bootstrapLogger.error(
    'Application startup failed',
    error instanceof Error ? error.stack : String(error),
  );
  process.exitCode = 1;
});
