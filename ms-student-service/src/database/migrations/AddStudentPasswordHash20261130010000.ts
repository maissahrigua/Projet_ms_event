import { MigrationInterface, QueryRunner } from 'typeorm';

/** Nullable additive column preserves existing accounts and all student records. */
export class AddStudentPasswordHash20261130010000 implements MigrationInterface {
  name = 'AddStudentPasswordHash20261130010000';

  async up(queryRunner: QueryRunner): Promise<void> {
    await queryRunner.query(`ALTER TABLE "students" ADD COLUMN IF NOT EXISTS "password_hash" character varying`);
  }

  async down(): Promise<void> {
    throw new Error('Automatic rollback is disabled to protect student account data.');
  }
}
