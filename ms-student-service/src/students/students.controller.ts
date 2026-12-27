import {
  Controller,
  Get,
  Post,
  Put,
  Patch,
  Body,
  Param,
  ParseIntPipe,
  NotFoundException,
} from '@nestjs/common';

import { StudentsService } from './students.service';
import { Student } from './entities/student.entity';
import { CreateStudentDto } from './dto/create-student.dto';
import { UpdateStudentDto } from './dto/update-student.dto';
@Controller('students')
export class StudentsController {
  constructor(private readonly studentsService: StudentsService) {}

  @Post()
  create(@Body() data: CreateStudentDto) {
    return this.studentsService.create(data);
  }

  @Get()
  findAll() {
    return this.studentsService.findAll();
  }

  @Get(':id')
  async findOne(@Param('id', ParseIntPipe) id: number) {
    const student = await this.studentsService.findOne(id);
    if (!student) {
      throw new NotFoundException('Student not found');
    }
    return student;
  }

@Put(':id')
async update(
  @Param('id', ParseIntPipe) id: number,
  @Body() data: UpdateStudentDto,
) {
    const student = await this.studentsService.update(id, data);
    if (!student) {
      throw new NotFoundException('Student not found');
    }
    return student;
  }

  @Patch(':id/status')
  async updateStatus(
    @Param('id', ParseIntPipe) id: number,
    @Body('statut') statut: string,
  ) {
    const student = await this.studentsService.updateStatus(id, statut);
    if (!student) {
      throw new NotFoundException('Student not found');
    }
    return student;
  }
}