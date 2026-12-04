import React from 'react';

interface ShreeCastLogoProps {
  className?: string;
}

export const ShreeCastLogo: React.FC<ShreeCastLogoProps> = ({
  className = 'w-9 h-9',
}) => {
  const blueGradId = React.useId();
  const purpleGradId = React.useId();

  return (
    <svg
      viewBox="0 0 1024 1024"
      xmlns="http://www.w3.org/2000/svg"
      role="img"
      aria-label="ShreeCast infinity ribbon logo"
      className={className}
    >
      <defs>
        <linearGradient id={blueGradId} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#13D8F2" />
          <stop offset="100%" stopColor="#0878FF" />
        </linearGradient>
        <linearGradient id={purpleGradId} x1="1" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="#8055FF" />
          <stop offset="100%" stopColor="#0878FF" />
        </linearGradient>
      </defs>

      <rect width="1024" height="1024" fill="#101827" rx="220" ry="220" />

      <path
        d="M 334 624 C 222 624 222 400 334 400 C 446 400 578 624 690 624 C 802 624 802 400 690 400"
        fill="none"
        stroke={`url(#${purpleGradId})`}
        strokeWidth="64"
        strokeLinecap="round"
        strokeLinejoin="round"
      />

      <path
        d="M 690 400 C 578 400 446 624 334 624"
        fill="none"
        stroke={`url(#${blueGradId})`}
        strokeWidth="64"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
};
