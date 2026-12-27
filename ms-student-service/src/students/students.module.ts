import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';

import { Student } from './entities/student.entity';
import { StudentProfile } from './entities/student-profile.entity';
import { StudentsController } from './students.controller';
import { StudentsService } from './students.service';
import { AuthController } from '../auth/auth.controller';
import { AuthService } from '../auth/auth.service';

@Module({
  imports: [
    TypeOrmModule.forFeature([Student, StudentProfile]),
  ],
  exports: [TypeOrmModule],
  controllers: [StudentsController, AuthController],
  providers: [StudentsService, AuthService],
})
export class StudentsModule {}
