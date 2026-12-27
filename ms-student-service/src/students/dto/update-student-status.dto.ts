import { IsIn, IsNotEmpty, IsString } from 'class-validator';

export class UpdateStudentStatusDto {
  @IsString()
  @IsNotEmpty({ message: 'Le statut est obligatoire' })
  @IsIn(['ACTIF', 'INACTIF'], {
    message: 'Le statut doit être ACTIF ou INACTIF',
  })
  statut: string;
}
