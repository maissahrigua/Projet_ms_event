import { ConflictException, NotFoundException } from '@nestjs/common';
import { getRepositoryToken } from '@nestjs/typeorm';
import { Test, TestingModule } from '@nestjs/testing';
import { QueryFailedError, Repository } from 'typeorm';
import { CreateStudentProfileDto } from './dto/create-student-profile.dto';
import { Student } from './entities/student.entity';
import { StudentProfile } from './entities/student-profile.entity';
import { StudentsService } from './students.service';

describe('StudentsService', () => {
  let service: StudentsService;
  let studentRepository: jest.Mocked<
    Pick<Repository<Student>, 'create' | 'save' | 'find' | 'findOneBy'>
  >;
  let profileRepository: jest.Mocked<
    Pick<Repository<StudentProfile>, 'create' | 'save' | 'findOne'>
  >;

  beforeEach(async () => {
    studentRepository = {
      create: jest.fn(),
      save: jest.fn(),
      find: jest.fn(),
      findOneBy: jest.fn(),
    };
    profileRepository = {
      create: jest.fn(),
      save: jest.fn(),
      findOne: jest.fn(),
    };

    const module: TestingModule = await Test.createTestingModule({
      providers: [
        StudentsService,
        {
          provide: getRepositoryToken(Student),
          useValue: studentRepository,
        },
        {
          provide: getRepositoryToken(StudentProfile),
          useValue: profileRepository,
        },
      ],
    }).compile();

    service = module.get<StudentsService>(StudentsService);
  });

  it('creates and returns a student', async () => {
    const student = { id: 1, nom: 'Diallo', prenom: 'Awa', email: 'awa@example.test' } as Student;
    studentRepository.create.mockReturnValue(student);
    studentRepository.save.mockResolvedValue(student);

    await expect(service.create(student)).resolves.toBe(student);
    expect(studentRepository.create).toHaveBeenCalledWith(student);
    expect(studentRepository.save).toHaveBeenCalledWith(student);
  });

  it('translates duplicate student emails to HTTP conflict', async () => {
    const student = { email: 'awa@example.test' } as Student;
    studentRepository.create.mockReturnValue(student);
    studentRepository.save.mockRejectedValue(
      new QueryFailedError('INSERT', [], { code: '23505' }),
    );

    await expect(service.create(student)).rejects.toBeInstanceOf(ConflictException);
  });

  it('lists students', async () => {
    const students = [{ id: 1 } as Student];
    studentRepository.find.mockResolvedValue(students);

    await expect(service.findAll()).resolves.toBe(students);
  });

  it('finds a student by id', async () => {
    const student = { id: 1 } as Student;
    studentRepository.findOneBy.mockResolvedValue(student);

    await expect(service.findOne(1)).resolves.toBe(student);
    expect(studentRepository.findOneBy).toHaveBeenCalledWith({ id: 1 });
  });

  it('returns null when updating a missing student', async () => {
    studentRepository.findOneBy.mockResolvedValue(null);

    await expect(service.update(1, { nom: 'Diallo' })).resolves.toBeNull();
    expect(studentRepository.save).not.toHaveBeenCalled();
  });

  it('updates an existing student', async () => {
    const student = { id: 1, nom: 'Old name' } as Student;
    studentRepository.findOneBy.mockResolvedValue(student);
    studentRepository.save.mockImplementation(async (value) => value as Student);

    await expect(service.update(1, { nom: 'New name' })).resolves.toMatchObject({
      id: 1,
      nom: 'New name',
    });
  });

  it('updates a student status', async () => {
    const student = { id: 1, statut: 'ACTIF' } as Student;
    studentRepository.findOneBy.mockResolvedValue(student);
    studentRepository.save.mockImplementation(async (value) => value as Student);

    await expect(service.updateStatus(1, 'INACTIF')).resolves.toMatchObject({
      id: 1,
      statut: 'INACTIF',
    });
  });

  it('rejects a profile for an unknown student', async () => {
    studentRepository.findOneBy.mockResolvedValue(null);

    await expect(service.createProfile(1, {})).rejects.toBeInstanceOf(NotFoundException);
    expect(profileRepository.save).not.toHaveBeenCalled();
  });

  it('rejects a duplicate profile', async () => {
    studentRepository.findOneBy.mockResolvedValue({ id: 1 } as Student);
    profileRepository.findOne.mockResolvedValue({ id: 5 } as StudentProfile);

    await expect(service.createProfile(1, {})).rejects.toBeInstanceOf(ConflictException);
    expect(profileRepository.save).not.toHaveBeenCalled();
  });

  it('creates one profile for an existing student', async () => {
    const student = { id: 1 } as Student;
    const dto: CreateStudentProfileDto = { filiere: 'Informatique' };
    const profile = { filiere: dto.filiere, student } as StudentProfile;
    studentRepository.findOneBy.mockResolvedValue(student);
    profileRepository.findOne.mockResolvedValue(null);
    profileRepository.create.mockReturnValue(profile);
    profileRepository.save.mockResolvedValue(profile);

    await expect(service.createProfile(1, dto)).resolves.toBe(profile);
    expect(profileRepository.create).toHaveBeenCalledWith(dto);
    expect(profileRepository.save).toHaveBeenCalledWith(profile);
  });

  it('finds a student profile', async () => {
    const profile = { id: 3 } as StudentProfile;
    studentRepository.findOneBy.mockResolvedValue({ id: 1 } as Student);
    profileRepository.findOne.mockResolvedValue(profile);

    await expect(service.findProfile(1)).resolves.toBe(profile);
  });

  it('rejects a missing profile', async () => {
    studentRepository.findOneBy.mockResolvedValue({ id: 1 } as Student);
    profileRepository.findOne.mockResolvedValue(null);

    await expect(service.findProfile(1)).rejects.toBeInstanceOf(NotFoundException);
  });

  it('updates an existing profile', async () => {
    const profile = { id: 3, bio: 'Old bio' } as StudentProfile;
    studentRepository.findOneBy.mockResolvedValue({ id: 1 } as Student);
    profileRepository.findOne.mockResolvedValue(profile);
    profileRepository.save.mockImplementation(async (value) => value as StudentProfile);

    await expect(service.updateProfile(1, { bio: 'New bio' })).resolves.toMatchObject({
      id: 3,
      bio: 'New bio',
    });
  });
});
