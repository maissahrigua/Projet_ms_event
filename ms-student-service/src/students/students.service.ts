import {
  Injectable,
  NotFoundException,
  ConflictException,
} from '@nestjs/common';

import { InjectRepository } from '@nestjs/typeorm';
import { QueryFailedError, Repository } from 'typeorm';

import { Student } from './entities/student.entity';
import { StudentProfile } from './entities/student-profile.entity';
import { CreateStudentProfileDto } from './dto/create-student-profile.dto';

@Injectable()
export class StudentsService {
  constructor(
    @InjectRepository(Student)
    private studentRepository: Repository<Student>,

    @InjectRepository(StudentProfile)
    private profileRepository: Repository<StudentProfile>,
  ) {}

  async create(data: Partial<Student>): Promise<Student> {
    const student = this.studentRepository.create(data);
    return await this.saveStudent(student);
  }

  async findAll(): Promise<Student[]> {
    return await this.studentRepository.find();
  }

  async findOne(id: number): Promise<Student | null> {
    return await this.studentRepository.findOneBy({ id });
  }

  async update(id: number, data: Partial<Student>): Promise<Student | null> {
    const student = await this.findOne(id);

    if (!student) {
      return null;
    }

    Object.assign(student, data);
    return await this.saveStudent(student);
  }

  async updateStatus(id: number, statut: string): Promise<Student | null> {
    const student = await this.findOne(id);

    if (!student) {
      return null;
    }

    student.statut = statut;
    return await this.saveStudent(student);
  }

  async createProfile(
    studentId: number,
    data: CreateStudentProfileDto,
  ): Promise<StudentProfile> {
    const student = await this.findOne(studentId);

    if (!student) {
      throw new NotFoundException('Student not found');
    }

    const existingProfile = await this.profileRepository.findOne({
      where: { student: { id: studentId } },
    });

    if (existingProfile) {
      throw new ConflictException('Student profile already exists');
    }

    const profile = this.profileRepository.create(data);
    profile.student = student;

    try {
      return await this.profileRepository.save(profile);
    } catch (error) {
      if (this.isUniqueViolation(error)) {
        throw new ConflictException('Student profile already exists');
      }
      throw error;
    }
  }

  async findProfile(studentId: number): Promise<StudentProfile> {
    const student = await this.findOne(studentId);

    if (!student) {
      throw new NotFoundException('Student not found');
    }

    const profile = await this.profileRepository.findOne({
      where: { student: { id: studentId } },
    });

    if (!profile) {
      throw new NotFoundException('Student profile not found');
    }

    return profile;
  }

  async updateProfile(
    studentId: number,
    data: CreateStudentProfileDto,
  ): Promise<StudentProfile> {
    const profile = await this.findProfile(studentId);

    Object.assign(profile, data);

    try {
      return await this.profileRepository.save(profile);
    } catch (error) {
      if (this.isUniqueViolation(error)) {
        throw new ConflictException('Student profile already exists');
      }
      throw error;
    }
  }

  private async saveStudent(student: Student): Promise<Student> {
    try {
      return await this.studentRepository.save(student);
    } catch (error) {
      if (this.isUniqueViolation(error)) {
        throw new ConflictException('A student with this email already exists');
      }
      throw error;
    }
  }

  private isUniqueViolation(error: unknown): boolean {
    return (
      error instanceof QueryFailedError &&
      (error.driverError as { code?: string }).code === '23505'
    );
  }
}
