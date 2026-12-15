import { Clipboard } from '@angular/cdk/clipboard';
import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

import { AlertComponent } from '../../../core/ui/alert.component';
import { NotificationService } from '../../../core/ui/notification.service';

export interface TimeClockUrlDialogData {
  name: string;
  eventPath: string;
  rotated: boolean;
}

/**
 * URL que se configura en el reloj ("HTTP Listening"). Se muestra una sola vez: el servidor solo
 * guarda el hash de su clave. Se copia con el Clipboard de CDK, como el secreto de las credenciales.
 */
@Component({
  selector: 'app-time-clock-url-dialog',
  standalone: true,
  imports: [MatDialogModule, MatButtonModule, MatIconModule, TranslocoPipe, AlertComponent],
  styles: [
    `
      h2, pre { margin: var(--nx-space-0); }
      pre { white-space: pre-wrap; word-break: break-all; }
      .valor__fila { display: flex; align-items: center; gap: var(--nx-space-2); margin-top: var(--nx-space-gap-related); }
      ol { padding-left: var(--nx-space-5); }
    `,
  ],
  template: `
    <div class="nx-capa__enc">
      <h2 class="nx-text-heading-3" mat-dialog-title>
        {{ (data.rotated ? 'timeClocks.url.titleRotated' : 'timeClocks.url.title') | transloco: { name: data.name } }}
      </h2>
    </div>
    <div class="nx-capa__cuerpo">
      <app-alert tone="warning">{{ 'timeClocks.url.warning' | transloco }}</app-alert>
      <div class="valor__fila">
        <pre class="nx-text-code">{{ url }}</pre>
        <button mat-icon-button type="button" [attr.aria-label]="'timeClocks.url.copy' | transloco" (click)="copy()">
          <mat-icon>content_copy</mat-icon>
        </button>
      </div>
      <ol class="nx-text-small">
        <li>{{ 'timeClocks.url.step1' | transloco }}</li>
        <li>{{ 'timeClocks.url.step2' | transloco: { host: host, path: data.eventPath } }}</li>
        <li>{{ 'timeClocks.url.step3' | transloco }}</li>
      </ol>
    </div>
    <div class="nx-capa__pie">
      <button mat-flat-button type="button" mat-dialog-close><mat-icon>check</mat-icon>{{ 'timeClocks.url.done' | transloco }}</button>
    </div>
  `,
})
export class TimeClockUrlDialogComponent {
  private readonly clipboard = inject(Clipboard);
  private readonly notify = inject(NotificationService);
  private readonly transloco = inject(TranslocoService);
  protected readonly data = inject<TimeClockUrlDialogData>(MAT_DIALOG_DATA);
  protected readonly host = location.host;
  protected readonly url = `${location.origin}${this.data.eventPath}`;

  protected copy(): void {
    if (this.clipboard.copy(this.url)) {
      this.notify.success(this.transloco.translate('timeClocks.url.copied'));
    } else {
      this.notify.error(this.transloco.translate('timeClocks.url.copyError'));
    }
  }
}
