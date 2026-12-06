import { Component, effect, input, output, signal } from '@angular/core';
import { traducirError } from '../ficha/ficha.modelos';
import { DatosProfesor, FichaProfesor } from './profesores.service';

/** El formulario de la ficha del profesor. Lo usan el administrador (/profesores) y el profesor (/mi-perfil). */
@Component({
  selector: 'app-editor-ficha-profesor',
  styles: `
    textarea {
      width: 100%;
      min-height: 4.5rem;
    }
  `,
  template: `
    <form (submit)="$event.preventDefault(); guardar.emit(datos())">
      <label
        >Celular
        <input
          name="celular"
          inputmode="tel"
          maxlength="20"
          [value]="datos().celular ?? ''"
          (input)="cambiar('celular', $event)"
      /></label>
      <label
        >Formación
        <textarea name="formacion" maxlength="1000" (input)="cambiar('formacion', $event)">{{
          datos().formacion ?? ''
        }}</textarea>
      </label>
      <label
        >Especialidades
        <input
          name="especialidades"
          maxlength="300"
          placeholder="Musculación, funcional…"
          [value]="datos().especialidades ?? ''"
          (input)="cambiar('especialidades', $event)"
      /></label>
      <label
        >Presentación (la ven los alumnos y, si se muestra, la página pública)
        <textarea name="presentacion" maxlength="1000" (input)="cambiar('presentacion', $event)">{{
          datos().presentacion ?? ''
        }}</textarea>
      </label>
      @if (errores().length) {
        <ul class="error" role="alert">
          @for (e of errores(); track e) {
            <li>{{ traducir(e) }}</li>
          }
        </ul>
      }
      <button type="submit" [disabled]="ocupado()">Guardar</button>
    </form>
  `,
})
export class EditorFichaProfesor {
  readonly ficha = input.required<FichaProfesor>();
  readonly errores = input<string[]>([]);
  readonly ocupado = input(false);
  readonly guardar = output<DatosProfesor>();

  protected readonly traducir = traducirError;
  protected readonly datos = signal<DatosProfesor>({
    celular: null,
    formacion: null,
    especialidades: null,
    presentacion: null,
  });

  constructor() {
    effect(() => {
      const f = this.ficha();
      this.datos.set({
        celular: f.celular,
        formacion: f.formacion,
        especialidades: f.especialidades,
        presentacion: f.presentacion,
      });
    });
  }

  protected cambiar(campo: keyof DatosProfesor, evento: Event): void {
    const valor = (evento.target as HTMLInputElement | HTMLTextAreaElement).value;
    this.datos.update((d) => ({ ...d, [campo]: valor }));
  }
}
