import { h, render } from 'vue'

// A native modal keeps focus inside the confirmation and maps Escape to cancel.
export function confirmAction(title: string, message: string, action: string) {
  return new Promise<boolean>((resolve) => {
    const host = document.createElement('div')
    document.body.append(host)
    render(
      h(
        'dialog',
        {
          class: 'confirm-action',
          'aria-labelledby': 'confirm-heading',
          'aria-describedby': 'confirm-message',
          onClose: (event: Event) => {
            const accepted = (event.target as HTMLDialogElement).returnValue === 'accept'
            render(null, host)
            host.remove()
            resolve(accepted)
          },
        },
        [
          h('h2', { id: 'confirm-heading' }, title),
          h('p', { id: 'confirm-message' }, message),
          h('form', { method: 'dialog' }, [
            h('button', { class: 'ghost-button', value: 'cancel', autofocus: true }, '取消'),
            h('button', { class: 'confirm-danger', value: 'accept' }, action),
          ]),
        ],
      ),
      host,
    )
    host.querySelector('dialog')!.showModal()
  })
}
