import { Test, TestingModule } from '@nestjs/testing';
import { StudentsController } from './students.controller';
import { StudentsService } from './students.service';

describe('StudentsController', () => {
  let controller: StudentsController;
  let studentsService: jest.Mocked<
    Pick<
      StudentsService,
      | 'create'
      | 'findAll'
      | 'findOne'
      | 'update'
      | 'updateStatus'
      | 'createProfile'
      | 'findProfile'
      | 'updateProfile'
    >
  >;

  beforeEach(async () => {
    studentsService = {
      create: jest.fn(),
      findAll: jest.fn(),
      findOne: jest.fn(),
      update: jest.fn(),
      updateStatus: jest.fn(),
      createProfile: jest.fn(),
      findProfile: jest.fn(),
      updateProfile: jest.fn(),
    };

    const module: TestingModule = await Test.createTestingModule({
      controllers: [StudentsController],
      providers: [{ provide: StudentsService, useValue: studentsService }],
    }).compile();

    controller = module.get<StudentsController>(StudentsController);
  });

  it('delegates student creation to the service', async () => {
    const request = { nom: 'Diallo', prenom: 'Awa', email: 'awa@example.test' };
    const created = { id: 1, ...request };
    studentsService.create.mockResolvedValue(created);

    await expect(controller.create(request)).resolves.toBe(created);
    expect(studentsService.create).toHaveBeenCalledWith(request);
  });

  it('delegates student list retrieval to the service', async () => {
    const students = [{ id: 1 }];
    studentsService.findAll.mockResolvedValue(students);

    await expect(controller.findAll()).resolves.toBe(students);
  });

  it('returns 404 when a student is missing', async () => {
    studentsService.findOne.mockResolvedValue(null);

    await expect(controller.findOne(999)).rejects.toMatchObject({ status: 404 });
  });
});
