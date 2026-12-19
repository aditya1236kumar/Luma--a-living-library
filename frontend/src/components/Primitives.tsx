import { useLayoutEffect, useId, useRef, type ReactNode, type ComponentProps } from 'react'
import { ChevronDown, X, type LucideIcon } from 'lucide-react'

export function Button({ className = '', ...props }: ComponentProps<'button'>) {
  return <button type="button" className={'btn ' + className} {...props} />
}

export function Select({
  label,
  children,
  ...props
}: ComponentProps<'select'> & { label: string }) {
  return (
    <label className="select">
      <span className="sr-only">{label}</span>
      <select {...props}>{children}</select>
      <ChevronDown size={16} />
    </label>
  )
}

export function Dialog({
  title,
  onClose,
  children,
}: {
  title: string
  onClose: () => void
  children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const heading = useId()
  useLayoutEffect(() => {
    const dialog = ref.current!
    const opener = document.activeElement
    dialog.showModal()
    return () => {
      dialog.close()
      if (opener instanceof HTMLElement) opener.focus({ preventScroll: true })
    }
  }, [])
  return (
    <dialog
      ref={ref}
      aria-labelledby={heading}
      onCancel={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <div className="dialog-body">
        <div className="row spread">
          <h2 id={heading}>{title}</h2>
          <button type="button" className="icon" aria-label="Close dialog" onClick={onClose}>
            <X />
          </button>
        </div>
        {children}
      </div>
    </dialog>
  )
}

export function Empty({
  icon: Icon,
  title,
  children,
}: {
  icon: LucideIcon
  title: string
  children: ReactNode
}) {
  return (
    <section className="empty">
      <Icon size={38} strokeWidth={1.3} />
      <h2>{title}</h2>
      {children}
    </section>
  )
}

export function Heading({
  title,
  description,
  children,
}: {
  title: string
  description?: string
  children?: ReactNode
}) {
  return (
    <div className="page-heading spread row">
      <div>
        <h1>{title}</h1>
        {description && <p>{description}</p>}
      </div>
      {children}
    </div>
  )
}
