import type { ButtonHTMLAttributes, ReactNode } from 'react';
import { cn } from '@/lib/utils';

interface ObsidianButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  children: ReactNode;
  variant?: 'gold' | 'glass';
}

export default function ObsidianButton({
  children,
  variant = 'gold',
  className,
  ...props
}: ObsidianButtonProps) {
  if (variant === 'glass') {
    return (
      <button
        type="button"
        className={cn(
          'group relative inline-flex cursor-pointer items-center justify-center gap-2 overflow-hidden whitespace-nowrap rounded-full border border-[#E5B95C]/35 bg-[#12131A]/85 px-5 py-3 text-sm font-semibold text-[#F8F6F0] backdrop-blur-md transition-[transform,border-color,color] duration-200 hover:-translate-y-0.5 hover:border-[#E5B95C] hover:text-[#F4DC8B] focus-visible:outline-2 focus-visible:outline-[#E5B95C]',
          className
        )}
        {...props}
      >
        <span className="relative z-10 inline-flex items-center gap-2 whitespace-nowrap">{children}</span>
      </button>
    );
  }

  return (
    <button
      type="button"
      className={cn(
        'bg-gold-metallic group relative inline-flex cursor-pointer items-center justify-center gap-2 overflow-hidden whitespace-nowrap rounded-full border border-[#F8ECC2]/70 px-6 py-3 text-sm font-bold text-[#060506] shadow-[0_10px_30px_-8px_rgba(229,193,88,0.55)] transition-[transform,box-shadow] duration-200 hover:-translate-y-0.5 hover:shadow-[0_14px_34px_-6px_rgba(229,193,88,0.75)] active:scale-[0.98] focus-visible:outline-2 focus-visible:outline-white',
        className
      )}
      {...props}
    >
      <span className="relative z-10 inline-flex items-center gap-2 whitespace-nowrap">{children}</span>
    </button>
  );
}
