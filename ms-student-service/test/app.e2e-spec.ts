import { ValidationPipe } from '@nestjs/common';
import { Test, TestingModule } from '@nestjs/testing';
import { INestApplication } from '@nestjs/common';
import request from 'supertest';
import { App } from 'supertest/types';
import { AppController } from '../src/app.controller';
import { AppService } from '../src/app.service';
import { StudentsController } from '../src/students/students.controller';
import { StudentsService } from '../src/students/students.service';

describe('CampusLife Student API (isolated HTTP tests)', () => {
  let app: INestApplication<App>;
  const student = {
    id: 1,
    nom: 'Diallo',
    prenom: 'Awa',
    email: 'awa@example.test',
    statut: 'ACTIF',
  };
  const profile = {
    id: 1,
    filiere: 'Informatique',
    niveauEtude: 'Licence 2',
    student: { id: 1 },
  };
  const studentsService = {
    create: jest.fn(),
    findAll: jest.fn(),
    findOne: jest.fn(),
    update: jest.fn(),
    updateStatus: jest.fn(),
    createProfile: jest.fn(),
    findProfile: jest.fn(),
    updateProfile: jest.fn(),
  };

  beforeAll(async () => {
    const moduleFixture: TestingModule = await Test.createTestingModule({
      controllers: [AppController, StudentsController],
      providers: [
        AppService,
        { provide: StudentsService, useValue: studentsService },
      ],
    }).compile();

    app = moduleFixture.createNestApplication();
    app.useGlobalPipes(
      new ValidationPipe({
        whitelist: true,
        forbidNonWhitelisted: true,
        transform: true,
      }),
    );
    await app.init();
  });

  beforeEach(() => {
    jest.clearAllMocks();
    studentsService.create.mockResolvedValue(student);
    studentsService.findAll.mockResolvedValue([student]);
    studentsService.findOne.mockResolvedValue(student);
    studentsService.update.mockResolvedValue(student);
    studentsService.updateStatus.mockResolvedValue({ ...student, statut: 'INACTIF' });
    studentsService.createProfile.mockResolvedValue(profile);
    studentsService.findProfile.mockResolvedValue(profile);
    studentsService.updateProfile.mockResolvedValue(profile);
  });

  afterAll(async () => {
    await app.close();
  });

  it('serves the root endpoint', () => {
    return request(app.getHttpServer())
      .get('/')
      .expect(200)
      .expect('Hello World!');
  });

  it('lists students', () => {
    return request(app.getHttpServer())
      .get('/students')
      .expect(200)
      .expect([student]);
  });

  it('gets a student by id', () => {
    return request(app.getHttpServer())
      .get('/students/1')
      .expect(200)
      .expect(student);
  });

  it('creates a student', () => {
    return request(app.getHttpServer())
      .post('/students')
      .send({ nom: 'Diallo', prenom: 'Awa', email: 'awa@example.test' })
      .expect(201)
      .expect(student);
  });

  it('rejects invalid and unknown student fields', () => {
    return request(app.getHttpServer())
      .post('/students')
      .send({ nom: '', prenom: 'Awa', email: 'invalid', unexpected: true })
      .expect(400)
      .then(() => expect(studentsService.create).not.toHaveBeenCalled());
  });

  it('updates a student', () => {
    return request(app.getHttpServer())
      .put('/students/1')
      .send({ nom: 'Diallo' })
      .expect(200)
      .expect(student);
  });

  it('updates student status', () => {
    return request(app.getHttpServer())
      .patch('/students/1/status')
      .send({ statut: 'INACTIF' })
      .expect(200)
      .expect({ ...student, statut: 'INACTIF' });
  });

  it('rejects an unsupported status', () => {
    return request(app.getHttpServer())
      .patch('/students/1/status')
      .send({ statut: 'SUSPENDU' })
      .expect(400)
      .then(() => expect(studentsService.updateStatus).not.toHaveBeenCalled());
  });

  it('creates, reads, and updates a profile', async () => {
    await request(app.getHttpServer())
      .post('/students/1/profile')
      .send({ filiere: 'Informatique', niveauEtude: 'Licence 2' })
      .expect(201)
      .expect(profile);

    await request(app.getHttpServer())
      .get('/students/1/profile')
      .expect(200)
      .expect(profile);

    await request(app.getHttpServer())
      .put('/students/1/profile')
      .send({ filiere: 'Mathematiques' })
      .expect(200)
      .expect(profile);
  });

  it('returns 404 when the service reports a missing student', () => {
    studentsService.findOne.mockResolvedValue(null);

    return request(app.getHttpServer()).get('/students/404').expect(404);
  });
});
