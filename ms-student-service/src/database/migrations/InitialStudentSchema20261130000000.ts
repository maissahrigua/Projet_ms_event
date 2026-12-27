import { MigrationInterface, QueryRunner } from 'typeorm';

/**
 * Creates the initial Student schema without replacing existing tables.
 * The migration is intentionally not reversible because dropping its tables
 * would delete student data.
 */
export class InitialStudentSchema20261130000000 implements MigrationInterface {
  name = 'InitialStudentSchema20261130000000';

  async up(queryRunner: QueryRunner): Promise<void> {
    await queryRunner.query(`
      CREATE TABLE IF NOT EXISTS "students" (
        "id" SERIAL NOT NULL,
        "nom" character varying NOT NULL,
        "prenom" character varying NOT NULL,
        "email" character varying NOT NULL,
        "statut" character varying NOT NULL DEFAULT 'ACTIF',
        CONSTRAINT "PK_campuslife_students_id" PRIMARY KEY ("id"),
        CONSTRAINT "UQ_campuslife_students_email" UNIQUE ("email")
      )
    `);

    await queryRunner.query(`
      CREATE TABLE IF NOT EXISTS "student_profiles" (
        "id" SERIAL NOT NULL,
        "filiere" character varying(120),
        "niveauEtude" character varying(80),
        "departement" character varying(120),
        "telephone" character varying(20),
        "photoUrl" character varying(500),
        "bio" text,
        "student_id" integer,
        CONSTRAINT "PK_campuslife_student_profiles_id" PRIMARY KEY ("id"),
        CONSTRAINT "UQ_campuslife_student_profiles_student" UNIQUE ("student_id"),
        CONSTRAINT "FK_campuslife_student_profiles_student"
          FOREIGN KEY ("student_id") REFERENCES "students" ("id") ON DELETE CASCADE
      )
    `);
  }

  async down(): Promise<void> {
    throw new Error(
      'Automatic rollback is disabled because dropping these tables would delete student data.',
    );
  }
}
